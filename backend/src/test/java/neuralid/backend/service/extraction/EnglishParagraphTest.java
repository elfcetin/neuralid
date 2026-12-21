package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.TurkishQKeyboard.DigraphClass;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// İngilizce paragraf (V14): metin tasarımı, fiziksel tuş modeli ve özellik adları
class EnglishParagraphTest {

    private static final long START = 1_700_000_000_000L;
    private static final double EPS = 1e-9;
    private final ParagraphFeatureExtractor extractor = new ParagraphFeatureExtractor();

    @Test
    void textIsLowercaseAsciiAndEveryDigraphOccursOftenEnough() {
        String text = ParagraphFeatureExtractor.TEXT_EN;
        assertTrue(text.chars().allMatch(c -> c < 128));
        assertFalse(text.chars().anyMatch(Character::isUpperCase));
        assertTrue(text.contains(",") && text.contains("."));
        for (String digraph : ParagraphFeatureExtractor.DIGRAPHS_EN) {
            int n = ParagraphFeatureExtractor.occurrences(text, digraph);
            assertTrue(n >= ParagraphFeatureExtractor.MIN_OCCURRENCES, digraph + " yalnızca " + n + " kez");
        }
        assertTrue(ParagraphFeatureExtractor.DWELL_CHARACTERS_EN.contains(" "));
        assertTrue(ParagraphFeatureExtractor.isEnglish(text));
        assertFalse(ParagraphFeatureExtractor.isEnglish(ParagraphFeatureExtractor.TEXT));
        assertFalse(ParagraphFeatureExtractor.isEnglish(null));
    }

    // Tasarım kuralı (Türkçe metindeki gibi): her kategoride en az 15 çift; uzak geçiş sıradan İngilizceden
    // (~%19) belirgin fazla
    @Test
    void textCoversEveryKeyboardCategory() {
        String text = ParagraphFeatureExtractor.TEXT_EN;
        Map<DigraphClass, Integer> counts = new EnumMap<>(DigraphClass.class);
        int pairs = 0;
        for (int i = 1; i < text.length(); i++) {
            NewInteractionEvent a = down(0, String.valueOf(text.charAt(i - 1)), null);
            NewInteractionEvent b = down(0, String.valueOf(text.charAt(i)), null);
            if (PhysicalKeyboard.isLetter(a) && PhysicalKeyboard.isLetter(b)) {
                pairs++;
                PhysicalKeyboard.classify(a, b).forEach(c -> counts.merge(c, 1, Integer::sum));
            }
        }
        for (DigraphClass c : List.of(DigraphClass.NEAR, DigraphClass.MID, DigraphClass.FAR, DigraphClass.SAME_HAND,
                DigraphClass.HAND_SWITCH, DigraphClass.SAME_FINGER)) {
            assertTrue(counts.getOrDefault(c, 0) >= 15, c + ": " + counts.get(c));
        }
        assertFalse(counts.containsKey(DigraphClass.TURKISH));
        assertTrue(counts.get(DigraphClass.FAR) / (double) pairs >= 0.27, "uzak oranı " + counts.get(DigraphClass.FAR) / (double) pairs);
    }

    @Test
    void migrationCarriesTheSameText() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/db/migration/V14__english_content.sql")) {
            assertNotNull(in);
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(sql.contains("'" + ParagraphFeatureExtractor.TEXT_EN + "'"));
        }
    }

    // Fiziksel tuş: Türkçe Q'da İngilizce "i" Quote tuşundadır; kategori karakterden değil tuştan gelir.
    // "ki": KeyK→KeyI yakın, KeyK→Quote orta uzaklık.
    @Test
    void categoriesComeFromThePhysicalKey() {
        FeatureVector usLayout = extract(List.of(focus(), down(100, "k", "KeyK"), up(160, "k", "KeyK"),
                down(300, "i", "KeyI"), up(370, "i", "KeyI")));
        assertEquals(200, usLayout.get("para_digraphNearMeanMs"), EPS);
        assertEquals(0, usLayout.get("para_digraphMidMeanMs"), EPS);

        FeatureVector turkishQ = extract(List.of(focus(), down(100, "k", "KeyK"), up(160, "k", "KeyK"),
                down(300, "i", "Quote"), up(370, "i", "Quote")));
        assertEquals(0, turkishQ.get("para_digraphNearMeanMs"), EPS);
        assertEquals(200, turkishQ.get("para_digraphMidMeanMs"), EPS);

        // Kod yoksa (eski istemci) karakter ABD Q düzeninde aranır: yakın
        FeatureVector noCode = extract(List.of(focus(), down(100, "k", null), up(160, "k", null),
                down(300, "i", null), up(370, "i", null)));
        assertEquals(200, noCode.get("para_digraphNearMeanMs"), EPS);
    }

    @Test
    void englishFeaturesHaveNoTurkishCategoryAndAreFixed() {
        FeatureVector empty = extract(List.of());
        FeatureVector typed = extract(List.of(focus(), down(100, "t", "KeyT"), up(160, "t", "KeyT"),
                down(300, "h", "KeyH"), up(370, "h", "KeyH")));
        assertArrayEquals(empty.names(), typed.names());
        List<String> names = List.of(typed.names());
        assertTrue(names.contains("para_flight_t_h"));
        assertTrue(names.contains("para_digraphFarMedianMs"));
        assertTrue(names.contains("para_errorsPer100"));
        assertFalse(names.contains("para_digraphTurkishMeanMs"));
        assertFalse(names.contains("para_" + ParagraphFeatureExtractor.TURKISH_DWELL_MEAN_MS));
        assertEquals(140, typed.get("para_flight_t_h"), EPS); // KEY_UP t 160 → h 300
        // Hata oranı İngilizce metne göre: "th" metindeki ilk iki karakter değil ("a ")
        assertEquals(100, typed.get("para_errorsPer100"), EPS);
    }

    private FeatureVector extract(List<NewInteractionEvent> events) {
        List<NewInteractionEvent> numbered = new ArrayList<>();
        for (NewInteractionEvent e : events) {
            numbered.add(new NewInteractionEvent(e.eventType(), e.timestamp(), e.value(), numbered.size(), e.keyCode()));
        }
        return extractor.extract(new ExtractionContext(UUID.randomUUID(), TaskType.PARAGRAPH, START, START + 60_000,
                numbered, ParagraphFeatureExtractor.TEXT_EN));
    }

    private static NewInteractionEvent focus() {
        return new NewInteractionEvent(EventType.FOCUS, START, "paragraph", 0, null);
    }

    private static NewInteractionEvent down(long t, String value, String code) {
        return new NewInteractionEvent(EventType.KEYSTROKE, START + t, value, 0, code);
    }

    private static NewInteractionEvent up(long t, String value, String code) {
        return new NewInteractionEvent(EventType.KEY_UP, START + t, value, 0, code);
    }
}
