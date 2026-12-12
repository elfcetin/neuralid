package neuralid.backend.api.bank;

// İstemciye dönen karar. Risk motoru (6. adım) gelene kadar her zaman ALLOW.
public enum RiskAction {
    ALLOW,
    STEP_UP,
    BLOCK
}
