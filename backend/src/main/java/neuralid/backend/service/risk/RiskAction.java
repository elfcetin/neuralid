package neuralid.backend.service.risk;

public enum RiskAction {
    // Demo sonuç ekranında "Kimlik doğrulandı"
    ALLOW,
    // Demo sonuç ekranında "Şüpheli". SMS doğrulaması (neuralbank.step-up.enabled) açıksa simüle SMS doğrulaması
    STEP_UP,
    // Reddet (demo sonuç ekranında "Reddedildi")
    BLOCK
}
