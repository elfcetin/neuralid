package neuralid.backend.api.bank;

public record RegisterRequest(String username, String password, String actorCode, Boolean consentGiven) {

    // Şifre ve kullanıcı adı loglara düşmesin
    @Override
    public String toString() {
        return "RegisterRequest[consentGiven=" + consentGiven + "]";
    }
}
