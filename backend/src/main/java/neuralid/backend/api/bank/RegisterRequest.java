package neuralid.backend.api.bank;

// synthetic: simüle katılımcı (analysis/synthetic/generate.py); yalnızca geçerli X-Admin-Token ile.
// language: testlerin içerik dili, "tr" (varsayılan) ya da "en" (V14); hesapla birlikte sabitlenir.
public record RegisterRequest(String username, String password, String actorCode, Boolean consentGiven,
                              Boolean synthetic, String language) {

    public RegisterRequest(String username, String password, String actorCode, Boolean consentGiven,
                           Boolean synthetic) {
        this(username, password, actorCode, consentGiven, synthetic, null);
    }

    // Şifre ve kullanıcı adı loglara düşmesin
    @Override
    public String toString() {
        return "RegisterRequest[consentGiven=" + consentGiven + ", synthetic=" + synthetic + ", language=" + language + "]";
    }
}
