package neuralid.backend.api.bank;

import neuralid.backend.service.risk.RiskAssessment;
import neuralid.backend.service.risk.RiskReason;

import java.util.List;

// Yalnızca DEMO cevaplarında. score: birikimli risk (0–1000); segmentScore: bu segmentin Scaled
// Manhattan skoru, profil yokken null.
public record RiskResponse(int score, Double segmentScore, List<RiskReason> reasons) {

    static RiskResponse of(RiskAssessment a) {
        return a == null ? null : new RiskResponse(a.riskScore(), a.behaviorScore(), a.reasons());
    }
}
