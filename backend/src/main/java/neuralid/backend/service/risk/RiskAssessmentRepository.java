package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

// risk_assessment tablosu (segment başına bir satır). JSONB ve "değiştiyse güncelle" için JDBC.
@Repository
public class RiskAssessmentRepository {

    // Aynı içerik tekrar yazılırsa satıra dokunulmaz; created_at ilk kararın zamanı olarak kalır
    private static final String UPSERT_SQL = """
            INSERT INTO risk_assessment AS r (session_id, bank_session_id, segment, profile_status, behavior_score,
                segment_risk, rule_points, risk_score, action, rules_fired, reasons, config, critical)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb)
            ON CONFLICT (session_id) DO UPDATE SET
                profile_status = EXCLUDED.profile_status, behavior_score = EXCLUDED.behavior_score,
                segment_risk = EXCLUDED.segment_risk, rule_points = EXCLUDED.rule_points,
                risk_score = EXCLUDED.risk_score, action = EXCLUDED.action,
                rules_fired = EXCLUDED.rules_fired, reasons = EXCLUDED.reasons, config = EXCLUDED.config,
                critical = EXCLUDED.critical
            WHERE (r.profile_status, r.behavior_score, r.segment_risk, r.rule_points, r.risk_score, r.action,
                   r.rules_fired, r.reasons, r.config, r.critical)
                IS DISTINCT FROM
                  (EXCLUDED.profile_status, EXCLUDED.behavior_score, EXCLUDED.segment_risk, EXCLUDED.rule_points,
                   EXCLUDED.risk_score, EXCLUDED.action, EXCLUDED.rules_fired, EXCLUDED.reasons, EXCLUDED.config,
                   EXCLUDED.critical)
            """;

    // Segment sırası = açılış sırası (task_session.started_at). Sıra config'den gelir; enum sırasına bağlı değil.
    private static final String SELECT_SQL = """
            SELECT r.segment, r.profile_status, r.behavior_score, r.segment_risk, r.rule_points, r.risk_score,
                   r.action, r.rules_fired, r.reasons::text AS reasons, r.critical::text AS critical
            FROM risk_assessment r
            JOIN task_session ts ON ts.session_id = r.session_id
            WHERE r.bank_session_id = ?
            """;
    private static final String ORDER_SQL = " ORDER BY ts.started_at, ts.session_id";
    // Bir segmentten önce açılanlar: yeniden skorlamada sonrakilerin satırı da vardır
    private static final String BEFORE_SQL = """
             AND (ts.started_at, ts.session_id) < (SELECT started_at, session_id FROM task_session WHERE session_id = ?)
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public RiskAssessmentRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    // Satır eklendiyse ya da değiştiyse true
    public boolean save(UUID sessionId, UUID bankSessionId, RiskAssessment a, RiskConfig config) {
        return jdbc.update(UPSERT_SQL, ps -> {
            ps.setObject(1, sessionId);
            ps.setObject(2, bankSessionId);
            ps.setString(3, a.segment().name());
            ps.setString(4, a.profileStatus().name());
            ps.setObject(5, a.behaviorScore(), Types.DOUBLE);
            ps.setObject(6, a.segmentRisk(), Types.INTEGER);
            ps.setInt(7, a.rulePoints());
            ps.setInt(8, a.riskScore());
            ps.setString(9, a.action().name());
            ps.setArray(10, ps.getConnection().createArrayOf("text",
                    a.rulesFired().stream().map(Enum::name).toArray()));
            ps.setString(11, json.writeValueAsString(a.reasons()));
            ps.setString(12, json.writeValueAsString(config));
            ps.setString(13, a.critical() == null ? null : json.writeValueAsString(a.critical()));
        }) > 0;
    }

    // Oturumun kararları, segmentlerin açılış sırasıyla
    public List<RiskAssessment> findByBankSession(UUID bankSessionId) {
        return jdbc.query(SELECT_SQL + ORDER_SQL, this::map, bankSessionId);
    }

    // Aynı oturumda bu segmentten önce açılan segmentlerin kararları, açılış sırasıyla
    public List<RiskAssessment> findBefore(UUID bankSessionId, UUID sessionId) {
        return jdbc.query(SELECT_SQL + BEFORE_SQL + ORDER_SQL, this::map, bankSessionId, sessionId);
    }

    private RiskAssessment map(ResultSet rs, int rowNum) throws SQLException {
        return new RiskAssessment(
                TaskType.valueOf(rs.getString("segment")),
                ProfileStatus.valueOf(rs.getString("profile_status")),
                rs.getObject("behavior_score", Double.class),
                rs.getObject("segment_risk", Integer.class),
                rs.getInt("rule_points"),
                rs.getInt("risk_score"),
                RiskAction.valueOf(rs.getString("action")),
                Arrays.stream((String[]) rs.getArray("rules_fired").getArray()).map(RiskRule::valueOf).toList(),
                List.of(json.readValue(rs.getString("reasons"), RiskReason[].class)),
                rs.getString("critical") == null ? null
                        : json.readValue(rs.getString("critical"), CriticalAssessment.class));
    }
}
