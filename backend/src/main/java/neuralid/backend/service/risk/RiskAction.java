package neuralid.backend.service.risk;

public enum RiskAction {
    ALLOW,
    // Simüle SMS doğrulaması
    STEP_UP,
    // Transferi durdur
    BLOCK
}
