package neuralid.backend.api.bank;

import neuralid.backend.db.BankMode;

public record LoginRequest(String username, String password, String actorCode, BankMode mode) {

    // Şifre ve kullanıcı adı loglara düşmesin
    @Override
    public String toString() {
        return "LoginRequest[mode=" + mode + "]";
    }
}
