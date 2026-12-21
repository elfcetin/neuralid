package neuralid.backend.service.admin;

import neuralid.backend.db.SessionStatus;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.risk.RiskAction;
import neuralid.backend.service.risk.RiskReason;
import tools.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Oturum detayında bir segment. Risk alanları risk_assessment'tan gelir; segment kapanmadıysa ya da
 * işlenemediyse null (reasons boş).
 *
 * @param behaviorScore Scaled Manhattan davranış skoru; ENROLLING'de null
 * @param rulePoints    bu segmentin toplama eklediği kural puanı
 * @param riskScore     bu segmentten sonraki birikimli toplam risk
 * @param config        kararda kullanılan eşikler ve kural puanları
 * @param summary       segment özeti (paragrafta tuş geçişi kategorileri ve hata oranı); yoksa boş
 * @param critical      kritik anomali katmanı (risk_assessment.critical); eski kararlarda null
 */
public record AdminSegment(UUID sessionId, TaskType segment, SessionStatus status, OffsetDateTime startedAt,
                           OffsetDateTime submittedAt, long eventCount, ProfileStatus profileStatus,
                           Double behaviorScore, Integer segmentRisk, Integer rulePoints, Integer riskScore,
                           RiskAction action, List<String> rulesFired, List<RiskReason> reasons, JsonNode config,
                           List<AdminMetric> summary, JsonNode critical) {
}
