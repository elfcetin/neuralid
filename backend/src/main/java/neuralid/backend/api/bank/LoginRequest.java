package neuralid.backend.api.bank;

import neuralid.backend.db.BankMode;

/**
 * @param skipStroop onay ekranında "Renk görme güçlüğüm var, Stroop testini atla" seçildi (isteğe bağlı,
 *                   yoksa false): oturumda Stroop açılmaz, bank_session.stroop_skipped'e yazılır
 */
public record LoginRequest(String username, String password, String actorCode, Boolean consentGiven, BankMode mode,
                           Boolean skipStroop) {

    // Şifre ve kullanıcı adı loglara düşmesin
    @Override
    public String toString() {
        return "LoginRequest[consentGiven=" + consentGiven + ", mode=" + mode + ", skipStroop=" + skipStroop + "]";
    }
}
