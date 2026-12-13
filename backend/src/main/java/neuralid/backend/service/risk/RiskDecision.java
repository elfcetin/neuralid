package neuralid.backend.service.risk;

import neuralid.backend.db.BankMode;

/**
 * Kaydedilen karar ve istemciye uygulanan hâli.
 *
 * @param applied    COLLECTION'da her zaman ALLOW
 * @param assessment istemciye gösterilecek risk; COLLECTION'da ve risk hesaplanamadıysa null
 */
public record RiskDecision(RiskAction applied, RiskAssessment assessment) {

    // Risk hesaplanamadı: akış kesilmez
    public static final RiskDecision UNASSESSED = new RiskDecision(RiskAction.ALLOW, null);

    static RiskDecision of(RiskAssessment assessment, BankMode mode, boolean stepUpPassed) {
        if (mode != BankMode.DEMO) {
            return UNASSESSED;
        }
        // SMS bir kez geçildiyse yeniden istenmez; BLOCK yine uygulanır
        boolean alreadyVerified = stepUpPassed && assessment.action() == RiskAction.STEP_UP;
        return new RiskDecision(alreadyVerified ? RiskAction.ALLOW : assessment.action(), assessment);
    }
}
