package neuralid.backend.service.extraction;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Frontend {@code keyCategory.js}'in Java karşılığı: KEYSTROKE / KEY_UP değerini tuş kategorisine çevirir.
 *
 * <p>V5'ten itibaren CODE_ENTRY dışındaki görevlerde değer ham tuştur ({@code KeyboardEvent.key},
 * ör. "a", "Ş", "7", "Backspace", "Shift"). Eski veride ve CODE_ENTRY'de değer zaten kategori adıdır;
 * o zaman olduğu gibi döner. Kategori adları büyük harfli olduğundan hiçbir {@code KeyboardEvent.key}
 * değeriyle çakışmaz (ör. "Enter" ≠ "ENTER").
 */
public final class KeyCategories {

    public static final String LETTER = "LETTER";
    public static final String DIGIT = "DIGIT";
    public static final String SPACE = "SPACE";
    public static final String PUNCTUATION = "PUNCTUATION";
    public static final String DELETION = "DELETION";
    public static final String ENTER = "ENTER";
    public static final String MODIFIER = "MODIFIER";
    public static final String NAVIGATION = "NAVIGATION";
    public static final String OTHER = "OTHER";

    public static final Set<String> ALL = Set.of(
            LETTER, DIGIT, SPACE, PUNCTUATION, DELETION, ENTER, MODIFIER, NAVIGATION, OTHER);

    private static final Set<String> MODIFIER_KEYS = Set.of("Shift", "Control", "Alt", "Meta", "CapsLock", "AltGraph");
    private static final Set<String> NAVIGATION_KEYS = Set.of(
            "ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown",
            "Home", "End", "PageUp", "PageDown", "Tab");

    // JS: /[\p{P}\p{S}]/u
    private static final Pattern PUNCTUATION_OR_SYMBOL = Pattern.compile("[\\p{P}\\p{S}]");

    private KeyCategories() {
    }

    // Değer kategori adıysa aynen, ham tuşsa keyCategory.js kurallarıyla kategori; null/boş → OTHER
    public static String categoryOf(String value) {
        if (value == null || value.isEmpty()) {
            return OTHER;
        }
        if (ALL.contains(value)) {
            return value;
        }
        return categoryOfKey(value);
    }

    // keyCategory.js ile birebir aynı sıra
    static String categoryOfKey(String key) {
        if (key.equals("Backspace") || key.equals("Delete")) return DELETION;
        if (key.equals("Enter")) return ENTER;
        if (key.equals(" ")) return SPACE;
        if (MODIFIER_KEYS.contains(key)) return MODIFIER;
        if (NAVIGATION_KEYS.contains(key)) return NAVIGATION;

        // Tek karakterlik (tek kod noktası) yazdırılabilir tuşlar
        if (key.codePointCount(0, key.length()) == 1) {
            int cp = key.codePointAt(0);
            if (Character.isLetter(cp)) return LETTER; // Türkçe harfler dahil
            if (Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER) return DIGIT;
            if (PUNCTUATION_OR_SYMBOL.matcher(key).matches()) return PUNCTUATION;
        }
        return OTHER;
    }
}
