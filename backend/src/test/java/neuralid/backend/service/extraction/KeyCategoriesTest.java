package neuralid.backend.service.extraction;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeyCategoriesTest {

    // keyCategory.js ile aynı sonuçlar
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "a          | LETTER",
            "Ş          | LETTER",
            "ı          | LETTER",
            "İ          | LETTER",
            "ğ          | LETTER",
            "7          | DIGIT",
            "\" \"      | SPACE",
            ",          | PUNCTUATION",
            ".          | PUNCTUATION",
            "+          | PUNCTUATION",
            "€          | PUNCTUATION",
            "Backspace  | DELETION",
            "Delete     | DELETION",
            "Enter      | ENTER",
            "Shift      | MODIFIER",
            "AltGraph   | MODIFIER",
            "CapsLock   | MODIFIER",
            "ArrowLeft  | NAVIGATION",
            "Tab        | NAVIGATION",
            "Escape     | OTHER",
            "F5         | OTHER",
            "Dead       | OTHER",
            "Unidentified | OTHER",
    })
    void rawKeysMapLikeFrontend(String key, String expected) {
        assertEquals(expected, KeyCategories.categoryOf(key));
    }

    @Test
    void categoryNamesPassThroughUnchanged() {
        for (String category : KeyCategories.ALL) {
            assertEquals(category, KeyCategories.categoryOf(category));
        }
    }

    @Test
    void nullAndEmptyAreOther() {
        assertEquals(KeyCategories.OTHER, KeyCategories.categoryOf(null));
        assertEquals(KeyCategories.OTHER, KeyCategories.categoryOf(""));
    }

    @Test
    void emojiIsSingleCodePointSymbol() {
        // JS: [..."😀"].length === 1 ve \p{S} → PUNCTUATION
        assertEquals(KeyCategories.PUNCTUATION, KeyCategories.categoryOf("😀"));
    }
}
