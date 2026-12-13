package neuralid.backend.service.bank;

import neuralid.backend.db.SessionVerification;
import neuralid.backend.db.VerificationStatus;

public enum ProfileStatus {
    // Profil henüz yok ya da bu segment profile girdi
    ENROLLING,
    // Profile göre skorlandı
    SCORED,
    // Doğrulama yapılamadı (ör. profil eski özellik setiyle kurulmuş)
    UNSCORED;

    // verification null: doğrulama yapılamadı
    public static ProfileStatus of(SessionVerification verification) {
        if (verification == null) {
            return UNSCORED;
        }
        return verification.getStatus() == VerificationStatus.ENROLLING ? ENROLLING : SCORED;
    }
}
