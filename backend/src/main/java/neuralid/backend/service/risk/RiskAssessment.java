package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;

import java.util.List;

/**
 * Bir segment sonundaki risk kararı (risk_assessment satırı).
 *
 * @param behaviorScore Scaled Manhattan; profile göre skorlanmadıysa null
 * @param segmentRisk   behaviorScore'un 0–1000 karşılığı; aynı durumda null
 * @param rulePoints    yalnızca bu segmentte tetiklenen kuralların puanı
 * @param riskScore     bu segmentten sonraki birikimli toplam, 0–1000
 * @param action        eşiklerin verdiği karar. Uygulanan aksiyon farklı olabilir: {@link RiskDecision}
 * @param rulesFired    bu segmentte tetiklenen kurallar
 * @param reasons       bu segmentin özellikleri ve kuralları, ardından önceki segmentlerin kuralları
 */
public record RiskAssessment(TaskType segment, ProfileStatus profileStatus, Double behaviorScore,
                             Integer segmentRisk, int rulePoints, int riskScore, RiskAction action,
                             List<RiskRule> rulesFired, List<RiskReason> reasons) {
}
