package neuralid.backend.service.analysis;

import neuralid.backend.config.DatabaseLocation;
import neuralid.backend.service.extraction.FeatureExtractionService;
import neuralid.backend.service.risk.RiskService;
import neuralid.backend.service.verification.VerificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Analiz için: bir veritabanı KOPYASINDA bütün NeuralBank segmentlerini ham olaylardan yeniden işler. Vektörler,
 * profiller, doğrulamalar ve risk kararları silinir; segmentler gönderilme sırasıyla (submitted_at) canlıdaki
 * akışla aynı adımlardan geçer: çıkarma → doğrulama (profil K. oturumda kurulur) → risk. Böylece eski ve yeni
 * algoritma aynı ham veriyle karşılaştırılır.
 *
 * <p>Veri siler; bu yüzden yalnızca yerel (localhost) ve Neon olmayan bir veritabanında, adı
 * {@code neuralid.reprocess.confirm-database} ile açıkça onaylanmışsa çalışır. Ham olaylara
 * (interaction_event), oturumlara ve görevlere dokunmaz.
 */
@Service
public class ReprocessService {

    private static final Logger log = LoggerFactory.getLogger(ReprocessService.class);

    public record Result(int segments, int failed) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final FeatureExtractionService extractionService;
    private final VerificationService verificationService;
    private final RiskService riskService;
    private final String url;
    private final String confirmed;

    public ReprocessService(JdbcTemplate jdbc, TransactionTemplate tx, FeatureExtractionService extractionService,
                            VerificationService verificationService, RiskService riskService,
                            @Value("${spring.datasource.url}") String url,
                            @Value("${neuralid.reprocess.confirm-database:}") String confirmed) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.extractionService = extractionService;
        this.verificationService = verificationService;
        this.riskService = riskService;
        this.url = url;
        this.confirmed = confirmed;
    }

    /** Çalıştırılabilir mi; değilse nedenini anlatan IllegalStateException. */
    static DatabaseLocation check(String url, String confirmed) {
        DatabaseLocation location = DatabaseLocation.parse(url);
        if (location.isNeon() || !location.isLocal()) {
            throw new IllegalStateException("reprocess yalnızca yerel bir kopyada çalışır, bu adres değil: "
                    + location.host());
        }
        if (confirmed == null || !confirmed.equals(location.database())) {
            throw new IllegalStateException("reprocess veri siler: veritabanı adını "
                    + "--neuralid.reprocess.confirm-database=" + location.database() + " ile onaylayın");
        }
        return location;
    }

    public Result run() {
        DatabaseLocation location = check(url, confirmed);
        log.warn("Reprocessing all bank segments from raw events in {}", location);

        List<UUID> segments = tx.execute(status -> {
            List<UUID> ids = jdbc.queryForList("""
                    select session_id from task_session
                    where bank_session_id is not null and submitted_at is not null
                      and status in ('SUBMITTED', 'PROCESSED', 'FAILED')
                    order by submitted_at, session_id""", UUID.class);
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
}
