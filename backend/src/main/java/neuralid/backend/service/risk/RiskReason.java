package neuralid.backend.service.risk;

import com.fasterxml.jackson.annotation.JsonInclude;
import neuralid.backend.db.TaskType;

/**
 * Kararın okunur bir nedeni; risk_assessment.reasons'ta ve DEMO cevabında bu biçimde. FEATURE'da
 * feature/label/contribution/value/profileMean, RULE'da rule/points dolu.
 *
 * @param segment nedenin oluştuğu segment; önceki segmentte tetiklenen kural da nedenler arasındadır
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RiskReason(Kind kind, TaskType segment, String feature, String label, Double contribution,
                         Double value, Double profileMean, RiskRule rule, Integer points, String text) {

    public enum Kind { FEATURE, RULE }

    static RiskReason feature(TaskType segment, String feature, String label, double contribution,
                              double value, double profileMean, String text) {
        return new RiskReason(Kind.FEATURE, segment, feature, label, contribution, value, profileMean,
                null, null, text);
    }

    static RiskReason rule(TaskType segment, RiskRule rule, int points, String text) {
        return new RiskReason(Kind.RULE, segment, null, null, null, null, null, rule, points, text);
    }
}
