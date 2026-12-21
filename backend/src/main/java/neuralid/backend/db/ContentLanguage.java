package neuralid.backend.db;

import java.util.Locale;

/**
 * Testlerin içerik dili (paragraf metni, Stroop kelimeleri). Hesaba bağlıdır: kayıt sırasında arayüz dilinden
 * gelir ve değişmez; böylece bir kişinin profili hep aynı görev sürümünden kurulur (profil görev sürümüne
 * bağlı, {@code VerificationService}). Arayüz dili ayrıdır ve serbestçe değişir. Veritabanında 'TR' / 'EN'
 * (V14); API'de "tr" / "en".
 */
public enum ContentLanguage {
    TR, EN;

    /** "en" → EN; boş, null ya da bilinmeyen → TR (varsayılan, eski istemciler) */
    public static ContentLanguage from(String code) {
        if (code == null) {
            return TR;
        }
        return "en".equals(code.trim().toLowerCase(Locale.ROOT)) ? EN : TR;
    }

    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }
}
