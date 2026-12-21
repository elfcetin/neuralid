package neuralid.backend.service.risk;

// Popülasyon kuralları: kişinin profili olmadan da çalışır
public enum RiskRule {
    PASTE_PASSWORD,
    // Eski NeuralBank TRANSFER kuralı: yeni kararlarda tetiklenmez, eski risk_assessment satırları okunabilsin
    // diye duruyor. Yerine PASTE_IN_TEST.
    PASTE_IBAN,
    // LOGIN dışındaki bir testte yapıştırma
    PASTE_IN_TEST,
    BOT_TYPING,
    PASSWORD_HESITATION,
    // Fare testinde neredeyse kusursuz yol ve sabit hız (insan dışı hareket)
    BOT_MOUSE
}
