package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;

/**
 * Bir segment sonundaki risk kararı (risk_assessment satırı).
 *
 * @param behaviorScore Scaled Manhattan; profile göre skorlanmadıysa null
 * @param segmentRisk   behaviorScore'un 0–1000 karşılığı; aynı durumda null
 * @param rulePoints    bu segmentin toplama eklediği kural puanı; önceki segmentte sayılmış kural yeniden
 *                      eklenmez
 * @param riskScore     bu segmentten sonraki birikimli toplam, 0–1000
 * @param action        eşiklerin verdiği karar. Uygulanan aksiyon farklı olabilir: {@link RiskDecision}
 * @param rulesFired    bu segmentte tetiklenen kurallar
 * @param reasons       bu segmentin özellikleri, ardından oturumda o ana kadar tetiklenen kurallar
 * @param critical      kritik anomali katmanının sonucu (analist paneli); DEMO istemcisine gönderilmez, eski
 *                      kararlarda null
 */
public record RiskAssessment(TaskType segment, ProfileStatus profileStatus, Double behaviorScore,
                             Integer segmentRisk, int rulePoints, int riskScore, RiskAction action,
                             List<RiskRule> rulesFired, List<RiskReason> reasons,
                             @JsonIgnore CriticalAssessment critical) {

    public RiskAssessment(TaskType segment, ProfileStatus profileStatus, Double behaviorScore, Integer segmentRisk,
                          int rulePoints, int riskScore, RiskAction action, List<RiskRule> rulesFired,
                          List<RiskReason> reasons) {
        this(segment, profileStatus, behaviorScore, segmentRisk, rulePoints, riskScore, action, rulesFired, reasons,
                null);
    }
}
