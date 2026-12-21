package neuralid.backend.api.bank;

// synthetic: simüle katılımcı (analysis/synthetic/generate.py); yalnızca geçerli X-Admin-Token ile
public record RegisterRequest(String username, String password, String actorCode, Boolean consentGiven,
                              Boolean synthetic) {

    // Şifre ve kullanıcı adı loglara düşmesin
    @Override
    public String toString() {
        return "RegisterRequest[consentGiven=" + consentGiven + ", synthetic=" + synthetic + "]";
    }
}
