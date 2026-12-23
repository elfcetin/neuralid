package neuralid.backend.service.publicstats;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Herkese açık istatistiklerin ham toplamları. Sorgular yalnızca sayı ve ortalama döndürür: hiçbir
 * kimlik (hesap, actor, oturum, segment id'si) ya da ham olay SQL'den çıkmaz. Beş kişiden az grupların
 * gizlenmesi {@link PublicStatsService}'te.
 *
 * Bir oturumun kararı, admin panelindeki gibi açılış sırasına göre son kararı olan segmentinkidir.
 * Kişi = klavyedeki kişi (bank_session.actor_id). Sentetik: hesap ya da actor simüle kullanıcı.
 *
 * {@code neuralid.public-stats.real-only=true} (yayında, render.yaml): sentetik oturumlar hiç sayılmaz;
 * gerçek katılımcı 5'e ulaşana kadar site "yeterli veri yok" gösterir. Yerelde kapalı (sentetik veriyle demo).
 */
@Repository
public class PublicStatsRepository {

    // Sentetik oturumu dışarıda bırakan koşul: hesap ve actor gerçek katılımcı
    static final String REAL_ONLY = " AND NOT coalesce(pa.synthetic, false) AND NOT coalesce(pc.synthetic, false)";

    private static final String SESSIONS_HEAD = """
            WITH s AS (
                SELECT b.genuine, b.actor_id,
                       (coalesce(pa.synthetic, false) OR coalesce(pc.synthetic, false)) AS synthetic,
                       last.risk_score, last.action
                FROM bank_session b
                LEFT JOIN participant pa ON pa.participant_id = b.account_id
                LEFT JOIN participant pc ON pc.participant_id = b.actor_id
                LEFT JOIN LATERAL (
                    SELECT r.risk_score, r.action FROM risk_assessment r
                    JOIN task_session ts ON ts.session_id = r.session_id
                    WHERE r.bank_session_id = b.bank_session_id
                    ORDER BY ts.started_at DESC, ts.session_id DESC LIMIT 1
                ) last ON true
                WHERE b.mode = 'COLLECTION'""";

    private final JdbcTemplate jdbc;
    private final String filter;
    private final String sessions;

    public PublicStatsRepository(JdbcTemplate jdbc,
                                 @Value("${neuralid.public-stats.real-only:false}") boolean realOnly) {
        this.jdbc = jdbc;
        this.filter = realOnly ? REAL_ONLY : "";
        this.sessions = sessionsCte(realOnly);
    }

    static String sessionsCte(boolean realOnly) {
        return SESSIONS_HEAD + (realOnly ? REAL_ONLY : "") + "\n)\n";
    }

    public Totals totals() {
        return jdbc.queryForObject(sessions + """
                SELECT count(DISTINCT actor_id) AS people, count(*) AS sessions,
                       count(risk_score) AS assessed, count(*) FILTER (WHERE synthetic) AS synthetic_sessions
                FROM s
                """, (rs, i) -> new Totals(rs.getInt("people"), rs.getInt("sessions"), rs.getInt("assessed"),
                rs.getInt("synthetic_sessions")));
    }

    // Kararı olan oturumlar, gerçek kullanıcı / saldırgan
    public List<GroupRow> groups() {
        return jdbc.query(sessions + """
                SELECT genuine, count(DISTINCT actor_id) AS people, count(*) AS sessions,
                       count(*) FILTER (WHERE action = 'ALLOW') AS allow_count,
                       count(*) FILTER (WHERE action = 'STEP_UP') AS step_up_count,
                       count(*) FILTER (WHERE action = 'BLOCK') AS block_count
                FROM s WHERE risk_score IS NOT NULL
                GROUP BY genuine
                """, (rs, i) -> new GroupRow(rs.getBoolean("genuine"), rs.getInt("people"), rs.getInt("sessions"),
                rs.getInt("allow_count"), rs.getInt("step_up_count"), rs.getInt("block_count")));
    }

    // Son riskin histogramı: binWidth genişliğinde, son kutu 1000'i de içerir
    public List<BinRow> riskBins(int binWidth, int binCount) {
        return jdbc.query(sessions + """
                SELECT genuine, least(risk_score / ?, ?) AS bin, count(*) AS n
                FROM s WHERE risk_score IS NOT NULL
                GROUP BY 1, 2
                """, (rs, i) -> new BinRow(rs.getBoolean("genuine"), rs.getInt("bin"), rs.getInt("n")),
                binWidth, binCount - 1);
    }

    // Skorlanmış segmentler (profil varken): segment tipi ve grup başına ortalamalar
    public List<SegmentRow> segments() {
        return jdbc.query("""
                SELECT r.segment, b.genuine, count(DISTINCT b.actor_id) AS people, count(*) AS n,
                       avg(r.behavior_score) AS mean_score, avg(r.segment_risk) AS mean_risk
                FROM risk_assessment r
                JOIN bank_session b ON b.bank_session_id = r.bank_session_id
                LEFT JOIN participant pa ON pa.participant_id = b.account_id
                LEFT JOIN participant pc ON pc.participant_id = b.actor_id
                WHERE r.behavior_score IS NOT NULL AND b.mode = 'COLLECTION'""" + filter + """

                GROUP BY r.segment, b.genuine
                ORDER BY r.segment, b.genuine DESC
                """, (rs, i) -> new SegmentRow(rs.getString("segment"), rs.getBoolean("genuine"), rs.getInt("people"),
                rs.getInt("n"), rs.getDouble("mean_score"), rs.getDouble("mean_risk")));
    }

    public record Totals(int people, int sessions, int assessed, int syntheticSessions) {
    }

    public record GroupRow(boolean genuine, int people, int sessions, int allow, int stepUp, int block) {
    }

    public record BinRow(boolean genuine, int bin, int count) {
    }

    public record SegmentRow(String segment, boolean genuine, int people, int count, double meanScore,
                             double meanRisk) {
    }
}
