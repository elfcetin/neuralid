package neuralid.backend.api.bank;

import neuralid.backend.db.BankMode;

public record LoginRequest(String username, String password, String actorCode, Boolean consentGiven, BankMode mode) {

    // Şifre ve kullanıcı adı loglara düşmesin
    @Override
    public String toString() {
        return "LoginRequest[consentGiven=" + consentGiven + ", mode=" + mode + "]";
    }
}
