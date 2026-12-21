package neuralid.backend.service.extraction;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Türkçe Q klavye modeli ve harf çifti (digraf) sınıflandırması. {@code analysis/paragraph/digraphs.py}'nin
 * Java karşılığı: kurallar ve eşikler aynı (paragraf metni o betikle seçildi).
 *
 * <p>Tuş merkezleri tuş genişliği birimiyle, satırlar standart kaydırmalı (ISO). El ve parmak on parmak
 * yazım düzenine göre. Kategoriler: uzaklık (yakın ≤ 1,5 / orta / uzak ≥ 5), aynı el / el değiştirme,
 * aynı parmak (iki farklı tuş), Türkçe karakter (ç ğ ı ö ş ü). Aynı tuşun tekrarı uzaklık ve parmak
 * kategorisine girmez.
 */
public final class TurkishQKeyboard {

    public static final double NEAR_MAX = 1.5;
    public static final double FAR_MIN = 5.0;
    private static final Locale TURKISH = Locale.forLanguageTag("tr");
    private static final Set<Integer> TURKISH_LETTERS = Set.of((int) 'ç', (int) 'ğ', (int) 'ı', (int) 'ö', (int) 'ş', (int) 'ü');

    public enum Hand { LEFT, RIGHT }

    public enum Finger { PINKY, RING, MIDDLE, INDEX }

    public record Key(int codePoint, double x, double y, Hand hand, Finger finger) {
    }

    // Özellik adlarında kullanılan kategori adları (ParagraphFeatureExtractor)
    public enum DigraphClass {
        NEAR("Near"), MID("Mid"), FAR("Far"), SAME_HAND("SameHand"), HAND_SWITCH("HandSwitch"),
        SAME_FINGER("SameFinger"), TURKISH("Turkish");

        private final String token;

        DigraphClass(String token) {
            this.token = token;
        }

        public String token() {
            return token;
        }
    }

    private static final Map<Integer, Key> KEYS = new HashMap<>();

    static {
        // satır, x kayması, tuşlar, parmaklar (S serçe, R yüzük, M orta, I işaret)
        row(0, 0.0, "1234567890*-", "SRMIIIIMRSSS");
        row(1, 0.5, "qwertyuıopğü", "SRMIIIIMRSSS");
        row(2, 0.75, "asdfghjklşi,", "SRMIIIIMRSSS");
        row(3, 0.25, "<zxcvbnmöç.", "SSRMIIIIMRS");
    }

    private static void row(int y, double offset, String keys, String fingers) {
        String left = "12345qwertasdfg<zxcvb";
        for (int i = 0; i < keys.length(); i++) {
            char c = keys.charAt(i);
            Finger finger = switch (fingers.charAt(i)) {
                case 'S' -> Finger.PINKY;
                case 'R' -> Finger.RING;
                case 'M' -> Finger.MIDDLE;
                default -> Finger.INDEX;
            };
            KEYS.put((int) c, new Key(c, offset + i, y, left.indexOf(c) >= 0 ? Hand.LEFT : Hand.RIGHT, finger));
        }
    }

    private TurkishQKeyboard() {
    }

    // Türkçe küçültme (I → ı, İ → i); tek karakter değilse null
    public static Integer normalize(String key) {
        if (key == null || key.codePointCount(0, key.length()) != 1) {
            return null;
        }
        return key.toLowerCase(TURKISH).codePointAt(0);
    }

    // Klavyedeki harf (Türkçe harfler dahil); rakam ve noktalama değil
    public static boolean isLetter(String key) {
        Integer cp = normalize(key);
        return cp != null && Character.isLetter(cp) && KEYS.containsKey(cp);
    }

    public static boolean isTurkishLetter(String key) {
        Integer cp = normalize(key);
        return cp != null && TURKISH_LETTERS.contains(cp);
    }

    public static Key key(String key) {
        Integer cp = normalize(key);
        return cp == null ? null : KEYS.get(cp);
    }

    public static double distance(Key a, Key b) {
        return Math.hypot(a.x() - b.x(), a.y() - b.y());
    }

    /** İki harfin kategorileri; ikisinden biri klavyede yoksa boş. */
    public static Set<DigraphClass> classify(String first, String second) {
        Key a = key(first);
        Key b = key(second);
        Set<DigraphClass> classes = EnumSet.noneOf(DigraphClass.class);
        if (a == null || b == null) {
            return classes;
        }
        if (a.codePoint() != b.codePoint()) {
            double d = distance(a, b);
            classes.add(d <= NEAR_MAX ? DigraphClass.NEAR : d >= FAR_MIN ? DigraphClass.FAR : DigraphClass.MID);
            if (a.hand() == b.hand() && a.finger() == b.finger()) {
                classes.add(DigraphClass.SAME_FINGER);
            }
        }
        classes.add(a.hand() == b.hand() ? DigraphClass.SAME_HAND : DigraphClass.HAND_SWITCH);
        if (TURKISH_LETTERS.contains(a.codePoint()) || TURKISH_LETTERS.contains(b.codePoint())) {
            classes.add(DigraphClass.TURKISH);
        }
        return classes;
    }
}
