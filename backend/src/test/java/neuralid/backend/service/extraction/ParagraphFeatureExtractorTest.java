package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.TurkishQKeyboard.DigraphClass;
import neuralid.backend.service.verification.ScaledManhattan;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Tasarlanmış paragraf yazma testi (PARAGRAPH)
class ParagraphFeatureExtractorTest {

    private static final long START = 1_700_000_000_000L;
    private static final double EPS = 1e-9;
    private static final String FIELD = "paragraph";

    private final ParagraphFeatureExtractor extractor = new ParagraphFeatureExtractor();

    // --- Metnin tasarımı ----------------------------------------------------------

    @Test
    void everyDesignedDigraphOccursOftenEnough() {
        for (String digraph : ParagraphFeatureExtractor.DIGRAPHS) {
            int n = ParagraphFeatureExtractor.occurrences(ParagraphFeatureExtractor.TEXT, digraph);
            assertTrue(n >= ParagraphFeatureExtractor.MIN_OCCURRENCES, digraph + " yalnızca " + n + " kez");
        }
    }

    // Balıkçı metni: küçük harf, şapkasız; ö yok (metin uzak geçişlere göre seçildi, docs/PLAN.md)
    @Test
    void textIsLowercaseWithTurkishLettersAndPunctuation() {
        String text = ParagraphFeatureExtractor.TEXT;
        for (String letter : List.of("ç", "ğ", "ı", "ş", "ü")) {
            assertTrue(text.contains(letter), letter);
        }
        assertFalse(text.chars().anyMatch(Character::isUpperCase));
        assertFalse(text.chars().anyMatch(c -> "âîû".indexOf(c) >= 0));
        assertTrue(text.contains(",") && text.contains("."));
        assertTrue(ParagraphFeatureExtractor.DWELL_CHARACTERS.contains(" "));
        assertTrue(ParagraphFeatureExtractor.DWELL_CHARACTERS.contains("ş"));
        assertFalse(ParagraphFeatureExtractor.DWELL_CHARACTERS.contains("ç")); // 2 örnek: dwell özelliği yok
    }

    // İstemciye verilen kopya (V10'daki task.content) extractor'ın metniyle aynı olmalı
    @Test
    void migrationCarriesTheSameText() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/db/migration/V10__paragraph_text.sql")) {
            assertNotNull(in);
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(sql.contains("'" + ParagraphFeatureExtractor.TEXT + "'"));
        }
    }

    // --- Özellikler -------------------------------------------------------------

    @Test
    void featureNamesAreFixedWhateverIsTyped() {
        FeatureVector empty = extract(List.of());
        FeatureVector typed = extract(new Events().focus(0).press(100, "S", 180).press(300, "a", 390).list);
        assertArrayEquals(empty.names(), typed.names());
        assertTrue(List.of(typed.names()).contains("para_flight_l_a"));
        assertTrue(List.of(typed.names()).contains("para_flight_ş_a"));
        assertTrue(List.of(typed.names()).contains("para_digraphFarMedianMs"));
        assertTrue(List.of(typed.names()).contains("para_dwell_SP"));
        assertTrue(List.of(typed.names()).contains("para_flight_LETTER_SPACE"));
        // 12 ortak yazma özelliği + 20 harf/boşluk basılı tutma + 11 çift + 2 kelime sınırı (PR #42'nin yapısı)
        // + Türkçe Q: 7 sınıf × ort/medyan, Türkçe basılı tutma, uzak/yakın oranı, hata oranı, duraksama sıklığı ve toplamı
        // + 9 hizalamaya dayalı hata özelliği (TextEntryErrorsTest) + 17 yönlü çift × 5 (PairTimingsTest)
        assertEquals(17, ParagraphFeatureExtractor.TEXT_PAIRS.size());
        assertEquals(64 + ParagraphFeatureExtractor.ERROR_FEATURES.size() + 5 * 17, typed.names().length);
    }

    @Test
    void digraphAndDwellUseRawKeysCaseInsensitively() {
        // Shift basılı "L", Shift önce bırakılır: "L" basılıp "l" bırakılır
        FeatureVector v = extract(new Events().focus(0)
                .key(50, "Shift").key(100, "L").keyUp(150, "Shift").keyUp(180, "l")
                .press(300, "a", 390)
                .press(500, " ", 560)
                .press(700, "b", 780).list);

        assertEquals(80, v.get("para_dwell_l"), EPS);
        assertEquals(90, v.get("para_dwell_a"), EPS);
        assertEquals(60, v.get("para_dwell_SP"), EPS);
        assertEquals(120, v.get("para_flight_l_a"), EPS);
        assertEquals(110, v.get("para_flight_LETTER_SPACE"), EPS);
        assertEquals(140, v.get("para_flight_SPACE_LETTER"), EPS);
        assertEquals(0, v.get("para_flight_a_r"), EPS); // örneği yok
        assertEquals(0, v.get("para_correctionCount"), EPS);
    }

    @Test
    void deletionBreaksTheDigraphAndCountsAsCorrection() {
        FeatureVector v = extract(new Events().focus(0)
                .press(100, "l", 180)
                .deletion(300, 370)
                .press(500, "a", 580).list);

        assertEquals(0, v.get("para_flight_l_a"), EPS);
        assertEquals(1, v.get("para_correctionCount"), EPS);
    }

    @Test
    void keysOutsideTheParagraphFieldAreIgnored() {
        FeatureVector v = extract(new Events()
                .press(100, "l", 180).press(300, "a", 390).list); // FOCUS yok
        assertEquals(0, v.get("para_flight_l_a"), EPS);
        assertEquals(0, v.get("para_totalTypingTimeMs"), EPS);
    }

    @Test
    void onlyParagraphFieldFeaturesAreScored() {
        // Eski çift özelliği ölçüm olarak kalır; yerini yönlü çiftler aldı (algo-v2)
        assertFalse(ScaledManhattan.isScored(TaskType.PARAGRAPH, "para_flight_l_a"));
        assertTrue(ScaledManhattan.isScored(TaskType.PARAGRAPH, "para_ud_l_a"));
        assertTrue(ScaledManhattan.isScored(TaskType.PARAGRAPH, "para_flight_LETTER_SPACE"));
        assertTrue(ScaledManhattan.isScored(TaskType.PARAGRAPH, "para_flightMeanMs"));
        assertFalse(ScaledManhattan.isScored(TaskType.PARAGRAPH, SegmentFeatures.PASTE_COUNT));
        assertFalse(ScaledManhattan.isScored(TaskType.PARAGRAPH, AbstractFeatureExtractor.MOUSE_SPEED_MEAN));
        assertTrue(FeatureVector.isMillisecondFeature("para_flight_l_a"));
        assertTrue(FeatureVector.isCountFeature("para_correctionCount"));
    }

    // BOT_TYPING kuralı paragraf alanına da uygulanır
    @Test
    void botTypingSignalCoversTheParagraphField() {
        Events events = new Events().focus(0);
        for (int i = 0; i < 10; i++) {
            events.press(100 + i * 40L, "a", 130 + i * 40L); // 10 ms aralık
        }
        SegmentSignals.Typing typing = SegmentSignals.of(TaskType.PARAGRAPH, events.list).typing().get(BankField.PARAGRAPH);
        assertNotNull(typing);
        assertEquals(9, typing.flights());
        assertEquals(10, typing.meanMs(), EPS);
    }

    // --- Türkçe Q klavye kategorileri, hata oranı, kısa duraksamalar ----------------

    @Test
    void digraphCategoriesUseDownToDownTimeAndAllowRollover() {
        // "kale": k↓10 a↓210 l↓390 e↓650 → ka 200, al 180, le 260 (üçü de uzak ve el değiştirme)
        FeatureVector v = extract(new Events().focus(0)
                .press(10, "k", 90).press(210, "a", 300).press(390, "l", 460).press(650, "e", 735).list);
        assertEquals((200 + 180 + 260) / 3.0, v.get("para_digraphFarMeanMs"), EPS);
        assertEquals(200, v.get("para_digraphFarMedianMs"), EPS);
        assertEquals((200 + 180 + 260) / 3.0, v.get("para_digraphHandSwitchMeanMs"), EPS);
        assertEquals(0, v.get("para_digraphNearMeanMs"), EPS);
        assertEquals(0, v.get("para_farNearRatio"), EPS); // yakın çift yok

        // Rollover: k, a bırakılmadan basılır → DD 60; KEY_UP → basış negatif, flight yok
        FeatureVector rollover = extract(new Events().focus(0)
                .key(0, "a").key(60, "k").keyUp(90, "a").keyUp(150, "k").list);
        assertEquals(60, rollover.get("para_digraphFarMeanMs"), EPS);
        assertEquals(0, rollover.get("para_flightMeanMs"), EPS);

        // "as" yakın (60), boşluk, "ak" uzak (180) → oran 3
        FeatureVector ratio = extract(new Events().focus(0)
                .press(0, "a", 50).press(60, "s", 110).press(250, " ", 300)
                .press(400, "a", 450).press(580, "k", 640).list);
        assertEquals(3.0, ratio.get("para_farNearRatio"), EPS);
    }

    @Test
    void spaceAndDeletionBreakPairsAndTurkishDwellIsSeparate() {
        FeatureVector v = extract(new Events().focus(0)
                .press(0, "a", 100).press(150, "ş", 290).press(400, " ", 490).press(600, "ı", 720)
                .press(800, "k", 860).deletion(900, 950).press(1000, "a", 1070).list);
        assertEquals((150 + 200) / 2.0, v.get("para_digraphTurkishMeanMs"), EPS); // "aş" ve "ık"; "ş␣" değil
        assertEquals(130, v.get("para_turkishDwellMeanMs"), EPS);      // ş 140, ı 120
        assertEquals(200, v.get("para_digraphNearMeanMs"), EPS);       // "ık" (yakın)
        assertEquals(150, v.get("para_digraphFarMeanMs"), EPS);        // yalnızca "aş"; "ka" silmeyle bölündü
    }

    @Test
    void errorRateFollowsTheTypedTextAgainstTheTaskContent() {
        // hedef "kale": k, a, x (yanlış), ⌫, l, e → 5 karakter basışı, 1 yanlış → 100'de 20
        FeatureVector v = extract("kale", new Events().focus(0)
                .press(0, "k", 80).press(200, "a", 280).press(400, "x", 480).deletion(600, 660)
                .press(800, "l", 880).press(1000, "e", 1080).list);
        assertEquals(20.0, v.get("para_errorsPer100"), EPS);
        assertEquals(0, v.get("para_pausesPer100"), EPS);               // aralıklar 200 ms
    }

    @Test
    void resetMarkerRestartsTheTextButKeepsTimings() {
        List<NewInteractionEvent> events = new Events().focus(0)
                .press(0, "x", 50).press(100, "y", 150)
                .focus(500, ParagraphFeatureExtractor.RESET_MARKER).focus(510, FIELD)
                .press(700, "k", 750).press(900, "a", 950).list;
        var typed = ParagraphFeatureExtractor.Typed.replay(events, "ka");
        assertEquals("ka", typed.text());
        assertEquals(4, typed.characterKeys());
        assertEquals(2, typed.wrongKeys());
        // İkinci denemenin çifti de ölçülür ("ka" uzak, 200 ms)
        assertEquals(200, extract("ka", events).get("para_digraphFarMeanMs"), EPS);

        // Alan dışından dönüş (yeni FOCUS) metni sıfırlamaz
        var refocus = ParagraphFeatureExtractor.Typed.replay(new Events().focus(0).press(0, "k", 50)
                .focus(100, "page").focus(200, FIELD).press(300, "a", 350).list, "ka");
        assertEquals("ka", refocus.text());
        assertEquals(0, refocus.wrongKeys());
    }

    @Test
    void shortPausesAreGapsOverHalfASecond() {
        FeatureVector v = extract(new Events().focus(0)
                .press(0, "k", 80).press(700, "a", 780).press(900, "l", 980).press(15_900, "e", 15_980).list);
        assertEquals(2 * 100.0 / 4, v.get("para_pausesPer100"), EPS);
        assertEquals(700 + 10_000, v.get("para_pauseTotalMs"), EPS);    // 15 sn → 10 sn sınırı
        assertEquals(450, v.get("para_digraphFarMedianMs"), EPS);       // ka 700, al 200; > 2 sn "le" sayılmaz
    }

    @Test
    void newFeaturesFollowTheFloorRules() {
        FeatureVector v = extract(List.of());
        for (DigraphClass c : DigraphClass.values()) {
            String mean = "para_" + ParagraphFeatureExtractor.digraphMean(c);
            assertTrue(List.of(v.names()).contains(mean), mean);
            assertTrue(FeatureVector.isMillisecondFeature(mean), mean);
            assertTrue(FeatureVector.isMillisecondFeature("para_" + ParagraphFeatureExtractor.digraphMedian(c)));
            assertTrue(ScaledManhattan.isScored(TaskType.PARAGRAPH, mean));
        }
        assertTrue(FeatureVector.isCountFeature("para_errorsPer100"));
        assertTrue(FeatureVector.isCountFeature("para_pausesPer100"));
        assertTrue(FeatureVector.isMillisecondFeature("para_pauseTotalMs"));
        assertTrue(FeatureVector.isMillisecondFeature("para_turkishDwellMeanMs"));
        assertFalse(FeatureVector.isCountFeature("para_farNearRatio") || FeatureVector.isMillisecondFeature("para_farNearRatio"));
        // Hiç hata yapmamış profil: tek hata (335 karakterde ≈ 0,3) 1'lik tabanla 0,3 MAD, aşırı tepki yok
        assertTrue(FeatureVector.isCountFeature("para_alignedErrorsPer100"));
        assertEquals(0.3, ScaledManhattan.contributions(TaskType.PARAGRAPH, new String[]{"para_alignedErrorsPer100"},
                new double[]{0.3}, new double[]{0}, new double[]{0},
                new neuralid.backend.service.verification.ParagraphWeights(0.45, 0.25, 0.1, 0.1, 0.1))
                .getFirst().contribution(), 1e-9);
    }

    private FeatureVector extract(String target, Events events) {
        return extractor.extract(new ExtractionContext(UUID.randomUUID(), TaskType.PARAGRAPH, START, START + 60_000,
                events.list, target));
    }

    private FeatureVector extract(String target, List<NewInteractionEvent> events) {
        return extractor.extract(new ExtractionContext(UUID.randomUUID(), TaskType.PARAGRAPH, START, START + 60_000,
                events, target));
    }

    private FeatureVector extract(List<NewInteractionEvent> events) {
        return extractor.extract(new ExtractionContext(UUID.randomUUID(), TaskType.PARAGRAPH, START, START + 60_000,
                events, ParagraphFeatureExtractor.TEXT));
    }

    private static final class Events {
        final List<NewInteractionEvent> list = new ArrayList<>();

        private Events add(EventType type, long t, String value) {
            list.add(new NewInteractionEvent(type, START + t, value, list.size()));
            return this;
        }

        Events focus(long t) {
            return add(EventType.FOCUS, t, FIELD);
        }

        Events focus(long t, String value) {
            return add(EventType.FOCUS, t, value);
        }

        Events key(long t, String key) {
            return add(EventType.KEYSTROKE, t, key);
        }

        Events keyUp(long t, String key) {
            return add(EventType.KEY_UP, t, key);
        }

        Events press(long down, String key, long up) {
            return key(down, key).keyUp(up, key);
        }

        Events deletion(long down, long up) {
            return add(EventType.DELETION, down, null).keyUp(up, "Backspace");
        }
    }
}
