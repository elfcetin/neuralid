package neuralid.backend.service.admin;

import neuralid.backend.db.BankMode;
import neuralid.backend.db.BankSessionStatus;
import neuralid.backend.db.SessionStatus;
import neuralid.backend.db.TaskType;
import neuralid.backend.db.TransferStatus;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.risk.RiskAction;
import neuralid.backend.service.risk.RiskReason;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// Analist paneli için salt okunur sorgular (bank_session + task_session + risk_assessment).
// transfer_status yalnızca eski NeuralBank oturumlarında doludur.
@Repository
public class AdminSessionRepository {

    // Segment sırası açılış sırasıdır (task_session.started_at); test listesi config'den gelir.
    // Son karar: en son açılan, kararı olan segmentinki
    // Oturum sentetik: hesap sahibi ya da klavyedeki kişi simüle katılımcı. Kayıt ve giriş ikisinin
    // karışmasını engeller (AuthService); yine de ikisinden biri yeter.
    private static final String SYNTHETIC = """
            EXISTS (SELECT 1 FROM participant p
                    WHERE p.participant_id IN (b.account_id, b.actor_id) AND p.synthetic)""";

    private static final String SUMMARY_SELECT = """
            SELECT b.bank_session_id, b.account_id, b.actor_id, b.genuine, b.mode, b.status, b.transfer_status,
                   b.step_up_passed, b.started_at, b.ended_at, b.input_device, b.screen_width, b.screen_height,
                   b.device_pixel_ratio, b.stroop_skipped, last.risk_score AS final_risk,
                   last.action AS final_action,
                   ARRAY(SELECT DISTINCT rule FROM risk_assessment r2, unnest(r2.rules_fired) AS rule
                         WHERE r2.bank_session_id = b.bank_session_id ORDER BY rule) AS rules_fired,
                   %s AS synthetic
            FROM bank_session b
            LEFT JOIN LATERAL (
                SELECT r.risk_score, r.action FROM risk_assessment r
                JOIN task_session ts ON ts.session_id = r.session_id
                WHERE r.bank_session_id = b.bank_session_id
                ORDER BY ts.started_at DESC, ts.session_id DESC LIMIT 1
            ) last ON true
            """.formatted(SYNTHETIC);

    private static final String SEGMENTS_SQL = """
            SELECT ts.session_id, t.task_type, ts.status, ts.started_at, ts.submitted_at,
                   (SELECT count(*) FROM interaction_event e WHERE e.session_id = ts.session_id) AS event_count,
                   r.profile_status, r.behavior_score, r.segment_risk, r.rule_points, r.risk_score, r.action,
                   r.rules_fired, r.reasons::text AS reasons, r.config::text AS config,
                   r.critical::text AS critical,
                   v.feature_names, v.features
            FROM task_session ts
            JOIN task t ON t.task_id = ts.task_id
            LEFT JOIN risk_assessment r ON r.session_id = ts.session_id
            LEFT JOIN behavior_vector v ON v.session_id = ts.session_id
            WHERE ts.bank_session_id = ?
            ORDER BY ts.started_at, ts.session_id
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public AdminSessionRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    // En yeni oturum önce
    public List<AdminSessionSummary> find(AdminSessionFilter filter) {
        StringBuilder where = new StringBuilder(" WHERE true");
        List<Object> args = new ArrayList<>();
        if (filter.mode() != null) {
            where.append(" AND b.mode = ?");
            args.add(filter.mode().name());
        }
        if (filter.genuine() != null) {
            where.append(" AND b.genuine = ?");
            args.add(filter.genuine());
        }
        if (filter.action() != null) {
            where.append(" AND last.action = ?");
            args.add(filter.action().name());
        }
        if (filter.source() != null) {
            where.append(filter.source() == AdminDataSource.SYNTHETIC ? " AND " : " AND NOT ").append(SYNTHETIC);
        }
        if (filter.before() != null) {
            where.append(" AND b.started_at < ?");
            args.add(filter.before());
        }
        args.add(filter.limit());
        String sql = SUMMARY_SELECT + where + " ORDER BY b.started_at DESC, b.bank_session_id DESC LIMIT ?";
        return jdbc.query(sql, (rs, i) -> summary(rs), args.toArray());
    }

    public Optional<AdminSessionSummary> findById(UUID bankSessionId) {
        return jdbc.query(SUMMARY_SELECT + " WHERE b.bank_session_id = ?", (rs, i) -> summary(rs), bankSessionId)
                .stream().findFirst();
    }

    public List<AdminSegment> findSegments(UUID bankSessionId) {
        return jdbc.query(SEGMENTS_SQL, (rs, i) -> {
            String profileStatus = rs.getString("profile_status");
            String reasons = rs.getString("reasons");
            String config = rs.getString("config");
            String action = rs.getString("action");
            TaskType type = TaskType.valueOf(rs.getString("task_type"));
            java.sql.Array names = rs.getArray("feature_names");
            java.sql.Array values = rs.getArray("features");
            return new AdminSegment(
                    rs.getObject("session_id", UUID.class),
                    type,
                    SessionStatus.valueOf(rs.getString("status")),
                    rs.getObject("started_at", OffsetDateTime.class),
                    rs.getObject("submitted_at", OffsetDateTime.class),
                    rs.getLong("event_count"),
                    profileStatus == null ? null : ProfileStatus.valueOf(profileStatus),
                    rs.getObject("behavior_score", Double.class),
                    rs.getObject("segment_risk", Integer.class),
                    rs.getObject("rule_points", Integer.class),
                    rs.getObject("risk_score", Integer.class),
                    action == null ? null : RiskAction.valueOf(action),
                    strings(rs.getArray("rules_fired")),
                    reasons == null ? List.of() : List.of(json.readValue(reasons, RiskReason[].class)),
                    config == null ? null : json.readTree(config),
                    AdminMetric.summary(type, names == null ? null : (String[]) names.getArray(),
                            values == null ? null : (Double[]) values.getArray()),
                    rs.getString("critical") == null ? null : json.readTree(rs.getString("critical")));
        }, bankSessionId);
    }

    private static AdminSessionSummary summary(ResultSet rs) throws SQLException {
        String transfer = rs.getString("transfer_status");
        String action = rs.getString("final_action");
        return new AdminSessionSummary(
                rs.getObject("bank_session_id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getObject("actor_id", UUID.class),
                rs.getBoolean("genuine"),
                BankMode.valueOf(rs.getString("mode")),
                BankSessionStatus.valueOf(rs.getString("status")),
                transfer == null ? null : TransferStatus.valueOf(transfer),
                rs.getBoolean("step_up_passed"),
                rs.getObject("started_at", OffsetDateTime.class),
                rs.getObject("ended_at", OffsetDateTime.class),
                rs.getObject("final_risk", Integer.class),
                action == null ? null : RiskAction.valueOf(action),
                strings(rs.getArray("rules_fired")),
                rs.getBoolean("synthetic"),
                rs.getString("input_device"),
                rs.getObject("screen_width", Integer.class),
                rs.getObject("screen_height", Integer.class),
                rs.getObject("device_pixel_ratio", Double.class),
                rs.getBoolean("stroop_skipped"));
    }

    private static List<String> strings(Array array) throws SQLException {
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }
}
