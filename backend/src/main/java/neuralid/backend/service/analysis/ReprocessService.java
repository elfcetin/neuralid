package neuralid.backend.service.analysis;

import neuralid.backend.config.DatabaseLocation;
import neuralid.backend.service.extraction.FeatureExtractionService;
import neuralid.backend.service.risk.RiskService;
import neuralid.backend.service.verification.VerificationService;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bütün NeuralBank segmentlerini ham olaylardan yeniden işler. Vektörler, profiller, doğrulamalar ve risk
 * kararları silinir; segmentler gönderilme sırasıyla (submitted_at) canlıdaki akışla aynı adımlardan geçer:
 * çıkarma → doğrulama (profil K. oturumda kurulur) → risk. Ham olaylara (interaction_event), oturumlara ve
 * görevlere dokunmaz.
 *
 * <p>Veri sildiği için:
 * <ul>
 *   <li>Her çalıştırmada veritabanı adı {@code --neuralid.reprocess.confirm-database=<ad>} ile yazılarak
 *       onaylanır.</li>
 *   <li>Yerel olmayan ya da Neon (ortak) veritabanında ayrıca açık bayrak gerekir:
 *       {@code --neuralid.reprocess.allow-shared-database=true} (yayın adımları, docs/PLAN.md). Bu bayrakla
 *       komut migration uygulamaz; bekleyen migration varsa durur.</li>
 *   <li>Kuru çalıştırma ({@code --neuralid.reprocess.dry-run=true}): onay kuralları aynı; salt okunur bir
 *       işlemde neyin silinip yeniden hesaplanacağını sayar, bekleyen migration'ları söyler, hiçbir şey
 *       yazmaz.</li>
 * </ul>
 */
@Service
public class ReprocessService {

    private static final Logger log = LoggerFactory.getLogger(ReprocessService.class);

    public record Result(int segments, int failed) {
    }

    /**
     * Kuru çalıştırmanın sayımı: yeniden işlenecek segmentler (durum ve moda göre), silinecek satırlar,
     * SUBMITTED'a dönecek segmentler, uygulanmamış migration'lar.
     */
    public record Plan(DatabaseLocation location, boolean shared, int segments, Map<String, Integer> segmentsByStatus,
                       Map<String, Integer> segmentsByMode, int bankSessions, int accounts,
                       Map<String, Integer> deletes, int statusResets, List<String> pendingMigrations) {

        public String describe() {
            StringBuilder s = new StringBuilder();
            s.append("Kuru çalıştırma (hiçbir şey yazılmadı): ").append(location)
                    .append(shared ? " [ORTAK veritabanı]" : " [yerel]").append('\n');
            s.append("  Yeniden işlenecek segment: ").append(segments)
                    .append(" (durum: ").append(segmentsByStatus).append("; mod: ").append(segmentsByMode)
                    .append("), banka oturumu: ").append(bankSessions).append(", hesap: ").append(accounts)
                    .append('\n');
            s.append("  Silinip yeniden hesaplanacak satırlar:\n");
            deletes.forEach((table, n) -> s.append("    ").append(table).append(": ").append(n).append('\n'));
            s.append("  SUBMITTED'a dönecek segment (PROCESSED/FAILED): ").append(statusResets).append('\n');
            s.append("  Uygulanmamış migration: ")
                    .append(pendingMigrations.isEmpty() ? "yok" : String.join(", ", pendingMigrations));
            if (!pendingMigrations.isEmpty()) {
                s.append("\n  UYARI: gerçek çalıştırmadan önce migration'lar uygulanmalı (deploy).");
            }
            return s.toString();
        }
    }

    // Yeniden işlenen segmentler: banka oturumuna ait, gönderilmiş
    private static final String SEGMENTS = " from task_session ts join bank_session b on b.bank_session_id = ts.bank_session_id"
            + " where ts.submitted_at is not null and ts.status in ('SUBMITTED', 'PROCESSED', 'FAILED')";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final TransactionTemplate readOnly;
    private final FeatureExtractionService extractionService;
    private final VerificationService verificationService;
    private final RiskService riskService;
    private final String url;
    private final String confirmed;
    private final boolean allowShared;

    public ReprocessService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
                            FeatureExtractionService extractionService,
                            VerificationService verificationService, RiskService riskService,
                            @Value("${spring.datasource.url}") String url,
                            @Value("${neuralid.reprocess.confirm-database:}") String confirmed,
                            @Value("${neuralid.reprocess.allow-shared-database:false}") boolean allowShared) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        this.extractionService = extractionService;
        this.verificationService = verificationService;
        this.riskService = riskService;
        this.url = url;
        this.confirmed = confirmed;
        this.allowShared = allowShared;
    }

    /** Çalıştırılabilir mi (kuru çalıştırma dahil); değilse nedenini anlatan IllegalStateException. */
    static DatabaseLocation check(String url, String confirmed, boolean allowShared) {
        DatabaseLocation location = DatabaseLocation.parse(url);
        if (isShared(location) && !allowShared) {
            throw new IllegalStateException("reprocess veri siler; bu veritabanı yerel değil ya da ortak (Neon): "
                    + location.host() + ". Bilerek çalıştırmak için --neuralid.reprocess.allow-shared-database=true "
                    + "ve --neuralid.reprocess.confirm-database=" + location.database() + " verin; önce "
                    + "--neuralid.reprocess.dry-run=true ile sayın (docs/PLAN.md, algo-v2 yayın adımları)");
        }
        if (confirmed == null || !confirmed.equals(location.database())) {
            throw new IllegalStateException("reprocess veri siler: veritabanı adını "
                    + "--neuralid.reprocess.confirm-database=" + location.database() + " ile onaylayın");
        }
        return location;
    }

    static boolean isShared(DatabaseLocation location) {
        return location.isNeon() || !location.isLocal();
    }

    /** Kuru çalıştırma: salt okunur işlemde sayar, hiçbir şey yazmaz. */
    public Plan dryRun() {
        DatabaseLocation location = check(url, confirmed, allowShared);
        return readOnly.execute(status -> plan(location));
    }

    public Result run() {
        DatabaseLocation location = check(url, confirmed, allowShared);
        Plan plan = readOnly.execute(status -> plan(location));
        if (!plan.pendingMigrations().isEmpty()) {
            throw new IllegalStateException("reprocess durdu, uygulanmamış migration var: "
                    + String.join(", ", plan.pendingMigrations()) + ". Önce deploy (migration'lar) yapılmalı.");
        }
        log.warn("Reprocessing all bank segments from raw events in {}\n{}", location,
                plan.describe().replace("Kuru çalıştırma (hiçbir şey yazılmadı)", "Plan"));

        List<UUID> segments = tx.execute(status -> {
            List<UUID> ids = jdbc.queryForList("select ts.session_id" + SEGMENTS
                    + " order by ts.submitted_at, ts.session_id", UUID.class);
            jdbc.update("delete from risk_assessment");
            jdbc.update("delete from session_verification");
            jdbc.update("delete from participant_profile");
            jdbc.update("delete from behavior_vector where session_id in "
                    + "(select session_id from task_session where bank_session_id is not null)");
            jdbc.update("""
                    update task_session set status = 'SUBMITTED'
                    where bank_session_id is not null and submitted_at is not null
                      and status in ('PROCESSED', 'FAILED')""");
            return ids;
        });

        int failed = 0;
        for (UUID id : segments) {
            try {
                extractionService.extract(id);
            } catch (Exception e) {
                failed++;
                log.error("Extraction failed for segment {}", id, e);
                extractionService.markFailed(id);
                continue;
            }
            try {
                verificationService.verify(id);
            } catch (Exception e) {
                log.error("Verification failed for segment {}", id, e);
            }
            try {
                riskService.assess(id);
            } catch (Exception e) {
                log.error("Risk assessment failed for segment {}", id, e);
            }
        }
        log.info("Reprocess: {} segments, {} extraction failures", segments.size(), failed);
        return new Result(segments.size(), failed);
    }

    private Plan plan(DatabaseLocation location) {
        Map<String, Integer> byStatus = counts("select ts.status, count(*)" + SEGMENTS
                + " group by ts.status order by ts.status");
        Map<String, Integer> byMode = counts("select b.mode, count(*)" + SEGMENTS + " group by b.mode order by b.mode");
        Map<String, Integer> deletes = new LinkedHashMap<>();
        deletes.put("risk_assessment", count("select count(*) from risk_assessment"));
        deletes.put("session_verification", count("select count(*) from session_verification"));
        deletes.put("participant_profile", count("select count(*) from participant_profile"));
        deletes.put("behavior_vector (banka segmentleri)", count("select count(*) from behavior_vector "
                + "where session_id in (select session_id from task_session where bank_session_id is not null)"));
        return new Plan(location, isShared(location),
                byStatus.values().stream().mapToInt(Integer::intValue).sum(), byStatus, byMode,
                count("select count(distinct ts.bank_session_id)" + SEGMENTS),
                count("select count(distinct b.account_id)" + SEGMENTS),
                deletes,
                count("""
                        select count(*) from task_session
                        where bank_session_id is not null and submitted_at is not null
                          and status in ('PROCESSED', 'FAILED')"""),
                pendingMigrations());
    }

    // Uygulanmamış migration'lar: Flyway yalnızca okur (flyway_schema_history), uygulamanın şemasında
    private List<String> pendingMigrations() {
        Flyway flyway = Flyway.configure().dataSource(jdbc.getDataSource()).load();
        MigrationInfo[] pending = flyway.info().pending();
        return Arrays.stream(pending == null ? new MigrationInfo[0] : pending)
                .map(m -> "V" + m.getVersion() + "__" + m.getDescription().replace(' ', '_'))
                .toList();
    }

    private int count(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class);
        return n == null ? 0 : n;
    }

    private Map<String, Integer> counts(String sql) {
        Map<String, Integer> result = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            result.put(rs.getString(1), rs.getInt(2));
        });
        return result;
    }
}
