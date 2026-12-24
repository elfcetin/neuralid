package neuralid.backend.service.risk;

// Bir kararda kullanılan ayarların tamamı (risk_assessment.config). verificationThreshold segment
// riskinin ölçeğidir: bu skor 500'e denk gelir.
public record RiskConfig(double verificationThreshold, RiskProperties risk, CriticalProperties critical) {

    public RiskConfig {
        if (!(verificationThreshold > 0)) {
            throw new IllegalArgumentException("verification threshold must be positive");
        }
        critical = critical == null ? CriticalProperties.defaults() : critical;
    }

    public RiskConfig(double verificationThreshold, RiskProperties risk) {
        this(verificationThreshold, risk, null);
    }
}
