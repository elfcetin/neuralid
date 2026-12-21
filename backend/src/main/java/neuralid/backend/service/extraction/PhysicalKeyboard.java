package neuralid.backend.service.extraction;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.service.extraction.TurkishQKeyboard.DigraphClass;
import neuralid.backend.service.extraction.TurkishQKeyboard.Finger;
import neuralid.backend.service.extraction.TurkishQKeyboard.Hand;
import neuralid.backend.service.extraction.TurkishQKeyboard.Key;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Fiziksel klavye modeli (İngilizce paragraf). Tuş konumu basılan karakterden değil, fiziksel tuştan
 * ({@code KeyboardEvent.code}, V13'ten beri {@code interaction_event.key_code}) gelir: "KeyI" hangi düzende
 * olursa olsun aynı yerdedir. Böylece İngilizce metin Türkçe Q, Türkçe F ya da ABD düzeninde yazılsa da uzaklık
 * kategorileri doğru çıkar. Kod yoksa (eski istemci) karakter ABD Q düzeninde aranır.
 *
 * <p>Geometri ve kurallar {@link TurkishQKeyboard} ile aynı: tuş genişliği birimiyle, kaydırmalı satırlar;
 * yakın ≤ 1,5, uzak ≥ 5; aynı el / el değiştirme; aynı parmak (iki farklı tuş). Türkçe karakter kategorisi
 * yok. {@code analysis/paragraph/en_keyboard.py} aynı modelle metni denetler.
 */
public final class PhysicalKeyboard {

    private static final Map<String, Key> BY_CODE = new HashMap<>();
    private static final Map<Integer, Key> BY_CHAR = new HashMap<>();

    static {
        // satır, x kayması, ABD Q karakterleri, fiziksel kodlar, parmaklar (S serçe, R yüzük, M orta, I işaret)
        row(0, 0.0, "1234567890-=", new String[]{"Digit1", "Digit2", "Digit3", "Digit4", "Digit5", "Digit6",
                "Digit7", "Digit8", "Digit9", "Digit0", "Minus", "Equal"}, "SRMIIIIMRSSS");
        row(1, 0.5, "qwertyuiop[]", letters("QWERTYUIOP", "BracketLeft", "BracketRight"), "SRMIIIIMRSSS");
        row(2, 0.75, "asdfghjkl;'", letters("ASDFGHJKL", "Semicolon", "Quote"), "SRMIIIIMRSS");
        row(3, 1.25, "zxcvbnm,./", letters("ZXCVBNM", "Comma", "Period", "Slash"), "SRMIIIIMRS");
    }

    private static String[] letters(String keys, String... extra) {
        String[] codes = new String[keys.length() + extra.length];
        for (int i = 0; i < keys.length(); i++) {
            codes[i] = "Key" + keys.charAt(i);
        }
        System.arraycopy(extra, 0, codes, keys.length(), extra.length);
        return codes;
    }

    private static void row(int y, double offset, String chars, String[] codes, String fingers) {
        String left = "12345qwertasdfgzxcvb";
        for (int i = 0; i < chars.length(); i++) {
            char c = chars.charAt(i);
            Finger finger = switch (fingers.charAt(i)) {
                case 'S' -> Finger.PINKY;
                case 'R' -> Finger.RING;
                case 'M' -> Finger.MIDDLE;
                default -> Finger.INDEX;
            };
            Key key = new Key(c, offset + i, y, left.indexOf(c) >= 0 ? Hand.LEFT : Hand.RIGHT, finger);
            BY_CODE.put(codes[i], key);
            BY_CHAR.put((int) c, key);
        }
    }

    private PhysicalKeyboard() {
    }

    /** Basılan tuşun fiziksel konumu: önce KeyboardEvent.code, yoksa karakter (ABD Q). */
    public static Key key(NewInteractionEvent e) {
        if (e.keyCode() != null) {
            Key byCode = BY_CODE.get(e.keyCode());
            if (byCode != null) {
                return byCode;
            }
        }
        if (e.value() == null || e.value().codePointCount(0, e.value().length()) != 1) {
            return null;
        }
        return BY_CHAR.get(e.value().toLowerCase(Locale.ROOT).codePointAt(0));
    }

    /** Harf basışı: değeri bir harf ve tuşu klavyede (fiziksel olarak) bulunuyor. */
    public static boolean isLetter(NewInteractionEvent e) {
        String v = e.value();
        return v != null && v.codePointCount(0, v.length()) == 1 && Character.isLetter(v.codePointAt(0))
                && key(e) != null;
    }

    /** İki basışın kategorileri; biri klavyede yoksa boş. */
    public static Set<DigraphClass> classify(NewInteractionEvent first, NewInteractionEvent second) {
        Key a = key(first);
        Key b = key(second);
        Set<DigraphClass> classes = EnumSet.noneOf(DigraphClass.class);
        if (a == null || b == null) {
            return classes;
        }
        if (a.x() != b.x() || a.y() != b.y()) {
            double d = TurkishQKeyboard.distance(a, b);
            classes.add(d <= TurkishQKeyboard.NEAR_MAX ? DigraphClass.NEAR
                    : d >= TurkishQKeyboard.FAR_MIN ? DigraphClass.FAR : DigraphClass.MID);
            if (a.hand() == b.hand() && a.finger() == b.finger()) {
                classes.add(DigraphClass.SAME_FINGER);
            }
        }
        classes.add(a.hand() == b.hand() ? DigraphClass.SAME_HAND : DigraphClass.HAND_SWITCH);
        return classes;
    }
}
