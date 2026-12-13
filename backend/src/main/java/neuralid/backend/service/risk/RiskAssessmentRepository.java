package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

import java.sql.Types;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

// risk_assessment tablosu (segment başına bir satır). JSONB ve "değiştiyse güncelle" için JDBC.
@Repository
public class RiskAssessmentRepository {

    // Aynı içerik tekrar yazılırsa satıra dokunulmaz; created_at ilk kararın zamanı olarak kalır
    private static final String UPSERT_SQL = """
            INSERT INTO risk_assessment AS r (session_id, bank_session_id, segment, profile_status, behavior_score,
                segment_risk, rule_points, risk_score, action, rules_fired, reasons, config)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb)
            ON CONFLICT (session_id) DO UPDATE SET
                profile_status = EXCLUDED.profile_status, behavior_score = EXCLUDED.behavior_score,
                segment_risk = EXCLUDED.segment_risk, rule_points = EXCLUDED.rule_points,
                risk_score = EXCLUDED.risk_score, action = EXCLUDED.action,
                rules_fired = EXCLUDED.rules_fired, reasons = EXCLUDED.reasons, config = EXCLUDED.config
            WHERE (r.profile_status, r.behavior_score, r.segment_risk, r.rule_points, r.risk_score, r.action,
                   r.rules_fired, r.reasons, r.config)
                IS DISTINCT FROM
                  (EXCLUDED.profile_status, EXCLUDED.behavior_score, EXCLUDED.segment_risk, EXCLUDED.rule_points,
                   EXCLUDED.risk_score, EXCLUDED.action, EXCLUDED.rules_fired, EXCLUDED.reasons, EXCLUDED.config)
            """;

    private static final String SELECT_SQL = """
            SELECT segment, profile_status, behavior_score, segment_risk, rule_points, risk_score, action,
                   rules_fired, reasons::text AS reasons
            FROM risk_assessment
            WHERE bank_session_id = ?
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
        }) > 0;
    }

    // Bank oturumunun kararları, segment sırasıyla (LOGIN → DASHBOARD → TRANSFER)
    public List<RiskAssessment> findByBankSession(UUID bankSessionId) {
        return jdbc.query(SELECT_SQL, (rs, i) -> new RiskAssessment(
                TaskType.valueOf(rs.getString("segment")),
                ProfileStatus.valueOf(rs.getString("profile_status")),
                rs.getObject("behavior_score", Double.class),
                rs.getObject("segment_risk", Integer.class),
                rs.getInt("rule_points"),
                rs.getInt("risk_score"),
                RiskAction.valueOf(rs.getString("action")),
                Arrays.stream((String[]) rs.getArray("rules_fired").getArray()).map(RiskRule::valueOf).toList(),
                List.of(json.readValue(rs.getString("reasons"), RiskReason[].class))
        ), bankSessionId).stream().sorted(Comparator.comparing(RiskAssessment::segment)).toList();
    }
}
