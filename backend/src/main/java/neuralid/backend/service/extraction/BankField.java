package neuralid.backend.service.extraction;

/**
 * Form alanları (giriş, eski NeuralBank formları ve testlerin yazma alanları): FOCUS.value'daki alan id'si (frontend TextField id'leri, docs/API.md) ve
 * alan özelliklerinin adına eklenen önek.
 */
public enum BankField {

    USERNAME("username", "user_"),
    PASSWORD("password", "pwd_"),
    RECIPIENT("recipient", "rcpt_"),
    IBAN("iban", "iban_"),
    AMOUNT("amount", "amt_"),
    DESCRIPTION("description", "desc_"),
    // Paragraf yazma testinin metin alanı
    PARAGRAPH("paragraph", "para_"),
    // Kod girişi testinin alanı (DIGIT_CODE)
    CODE("code", "code_");

    private final String id;
    private final String prefix;

    BankField(String id, String prefix) {
        this.id = id;
        this.prefix = prefix;
    }

    public String id() {
        return id;
    }

    public String prefix() {
        return prefix;
    }

    // Bilinmeyen id (ya da null) için null
    static BankField fromId(String id) {
        for (BankField field : values()) {
            if (field.id.equals(id)) {
                return field;
            }
        }
        return null;
    }

    // Özelliğin ait olduğu alan; alan öneki yoksa (segmentin ortak özelliği) null
    public static BankField ofFeature(String featureName) {
        for (BankField field : values()) {
            if (featureName.startsWith(field.prefix)) {
                return field;
            }
        }
        return null;
    }

    // "pwd_pauseCount" → "pauseCount"; alan öneki yoksa ad olduğu gibi
    public static String stripPrefix(String featureName) {
        BankField field = ofFeature(featureName);
        return field == null ? featureName : featureName.substring(field.prefix.length());
    }
}
