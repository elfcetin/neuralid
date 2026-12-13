package neuralid.backend.service.risk;

import neuralid.backend.db.BankMode;
import neuralid.backend.db.TaskType;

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
     * Durdurulacak bir transfer henüz yokken (LOGIN, DASHBOARD) BLOCK da SMS doğrulaması demektir; SMS bir
     * kez geçildiyse yeniden istenmez. TRANSFER'de BLOCK her durumda uygulanır.
     */
    static RiskDecision of(RiskAssessment assessment, BankMode mode, boolean stepUpPassed) {
        if (mode != BankMode.DEMO) {
            return UNASSESSED;
        }
        boolean transferBlocked = assessment.action() == RiskAction.BLOCK && assessment.segment() == TaskType.TRANSFER;
        return new RiskDecision(stepUpPassed && !transferBlocked ? RiskAction.ALLOW : assessment.action(), assessment);
    }
}
