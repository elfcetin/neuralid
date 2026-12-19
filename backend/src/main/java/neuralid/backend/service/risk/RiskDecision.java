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

    /**
     * DEMO'da eşiklerin kararı. SMS doğrulaması (neuralbank.step-up.enabled) bir kez geçildiyse STEP_UP
     * yeniden istenmez; BLOCK her durumda kalır. Oturumun son segmentindeki karar demo sonuç ekranıdır.
     */
    static RiskDecision of(RiskAssessment assessment, BankMode mode, boolean stepUpPassed) {
        if (mode != BankMode.DEMO) {
            return UNASSESSED;
        }
        boolean waived = stepUpPassed && assessment.action() == RiskAction.STEP_UP;
        return new RiskDecision(waived ? RiskAction.ALLOW : assessment.action(), assessment);
    }
}
