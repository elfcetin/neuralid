package neuralid.backend.service.risk;

// Popülasyon kuralları: kişinin profili olmadan da çalışır
public enum RiskRule {
    PASTE_PASSWORD,
    PASTE_IBAN,
    BOT_TYPING,
    PASSWORD_HESITATION
}
