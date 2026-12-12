package neuralid.backend.service.bank;

public enum ProfileStatus {
    // Profil henüz yok ya da bu segment profile girdi
    ENROLLING,
    // Profile göre skorlandı
    SCORED,
    // Doğrulama yapılamadı (ör. profil eski özellik setiyle kurulmuş)
    UNSCORED
}
