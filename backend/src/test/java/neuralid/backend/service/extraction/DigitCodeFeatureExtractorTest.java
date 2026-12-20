package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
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

// Kod girişi testi (DIGIT_CODE)
class DigitCodeFeatureExtractorTest {

    private static final long START = 1_700_000_000_000L;
    private static final double EPS = 1e-9;
    private static final String P = DigitCodeFeatureExtractor.PREFIX;

    private final DigitCodeFeatureExtractor extractor = new DigitCodeFeatureExtractor();

    // --- Kodların tasarımı -------------------------------------------------------------

    @Test
    void codesCoverEveryDigitAndAllDistances() {
        String all = String.join("", DigitCodeFeatureExtractor.CODES);
        for (char d = '0'; d <= '9'; d++) {
            final char digit = d;
            assertTrue(all.chars().filter(c -> c == digit).count() >= 3, "rakam " + d);
        }
        int[] counts = new int[DigitCodeFeatureExtractor.Distance.values().length];
        for (String code : DigitCodeFeatureExtractor.CODES) {
            assertEquals(DigitCodeFeatureExtractor.CODE_LENGTH, code.length());
            for (int i = 1; i < code.length(); i++) {
                counts[DigitCodeFeatureExtractor.distance(code.substring(i - 1, i), code.substring(i, i + 1)).ordinal()]++;
            }
        }
        assertTrue(counts[DigitCodeFeatureExtractor.Distance.NEAR.ordinal()] >= 7);
        assertTrue(counts[DigitCodeFeatureExtractor.Distance.MID.ordinal()] >= 7);
        assertTrue(counts[DigitCodeFeatureExtractor.Distance.FAR.ordinal()] >= 7);
        assertTrue(counts[DigitCodeFeatureExtractor.Distance.REPEAT.ordinal()] >= 2);
    }

    // İstemciye verilen kopya (V12'deki task.content) koddakiyle aynı olmalı
    @Test
    void migrationCarriesTheSameCodes() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/db/migration/V12__code_and_stroop.sql")) {
            assertNotNull(in);
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(sql.contains("'DIGIT_CODE', 1, '" + DigitCodeFeatureExtractor.CONTENT + "'"));
        }
        assertEquals(DigitCodeFeatureExtractor.CODES, DigitCodeFeatureExtractor.codes(DigitCodeFeatureExtractor.CONTENT));
        assertEquals(DigitCodeFeatureExtractor.CODES, DigitCodeFeatureExtractor.codes("bozuk içerik"));
    }

    @Test
    void distanceFollowsTheDigitRow() {
        assertEquals(DigitCodeFeatureExtractor.Distance.NEAR, DigitCodeFeatureExtractor.distance("9", "0"));
        assertEquals(DigitCodeFeatureExtractor.Distance.FAR, DigitCodeFeatureExtractor.distance("1", "0"));
        assertEquals(DigitCodeFeatureExtractor.Distance.MID, DigitCodeFeatureExtractor.distance("2", "5"));
        assertEquals(DigitCodeFeatureExtractor.Distance.REPEAT, DigitCodeFeatureExtractor.distance("4", "4"));
    }

    // --- Özellikler ----------------------------------------------------------------

    @Test
    void featureNamesAreFixedWhateverIsTyped() {
        FeatureVector empty = extract(List.of());
        FeatureVector typed = extract(new Events().focus(0).type(100, "73").list);
        assertArrayEquals(empty.names(), typed.names());
        List<String> names = List.of(typed.names());
        for (String n : List.of("dwell_0", "dwell_9", "digraphNearMs", "digraphFarMs", "enterLatencyMs",
                "interCodeMs", "codeTimeMs", "wrongCodeCount", "dwellMeanMs")) {
            assertTrue(names.contains(P + n), n);
        }
    }

    @Test
    void digraphsByDistanceAndEnterTimings() {
        // "736431" doğru, Enter; sonra "2" ile sıradaki kod başlar
        Events e = new Events().focus(0);
        long t = 100;
        for (char c : "736431".toCharArray()) {
            e.press(t, String.valueOf(c), t + 80);
            t += 200;
        }
        e.press(t + 100, "Enter", t + 170);          // son rakam t-200'de basıldı → 300 ms
        e.press(t + 500, "2", t + 580);              // Enter'dan 400 ms sonra
        FeatureVector v = extract(e.list);

        // Rakam satırında 7→3 uzak (4 tuş), 3→6, 6→4, 3→1 orta, 4→3 komşu; hepsi 200 ms arayla
        assertEquals(200, v.get(P + "digraphNearMs"), EPS);
        assertEquals(200, v.get(P + "digraphMidMs"), EPS);
        assertEquals(200, v.get(P + "digraphFarMs"), EPS);
        assertEquals(0, v.get(P + "digraphRepeatMs"), EPS);
        assertEquals(300, v.get(P + "enterLatencyMs"), EPS);
        assertEquals(400, v.get(P + "interCodeMs"), EPS);
        assertEquals(1300, v.get(P + "codeTimeMs"), EPS);   // ilk rakam 100 → Enter 1400
        assertEquals(80, v.get(P + "dwell_7"), EPS);
        assertEquals(0, v.get(P + "wrongCodeCount"), EPS);
    }

    @Test
    void wrongSubmissionIsCountedAndRetried() {
        // İlk deneme yanlış ("736432"), ikincisi Backspace ile düzeltilmiş doğru kod
        Events e = new Events().focus(0).type(100, "736432").enter(1500)
                .type(2000, "736430").deletion(3500).type(3700, "1").enter(4000)
                .type(4500, "215208").enter(6000);
        DigitCodeFeatureExtractor.Entry entry = DigitCodeFeatureExtractor.Entry.replay(e.list, DigitCodeFeatureExtractor.CODES);
        assertEquals(1, entry.wrong());
        assertEquals(3, entry.codeTimes().size());
        FeatureVector v = extract(e.list);
        assertEquals(1, v.get(P + "wrongCodeCount"), EPS);
        assertEquals(1, v.get(P + "correctionCount"), EPS);
    }

    @Test
    void afterThreeWrongTriesTheNextCodeIsExpected() {
        Events e = new Events().focus(0)
                .type(100, "111111").enter(700).type(1000, "222222").enter(1600).type(2000, "333333").enter(2600)
                .type(3000, "215208").enter(3600);   // artık ikinci kod bekleniyor: doğru
        assertEquals(3, DigitCodeFeatureExtractor.Entry.replay(e.list, DigitCodeFeatureExtractor.CODES).wrong());
    }

    @Test
    void extraDigitsBeyondSixAreIgnoredLikeTheBrowser() {
        Events e = new Events().focus(0).type(100, "7364319").enter(1500);   // maxLength 6: 9 alana girmez
        assertEquals(0, DigitCodeFeatureExtractor.Entry.replay(e.list, DigitCodeFeatureExtractor.CODES).wrong());
    }

    @Test
    void onlyCodeFieldFeaturesAreScoredAndBotRuleCoversTheField() {
        assertTrue(ScaledManhattan.isScored(TaskType.DIGIT_CODE, P + "digraphFarMs"));
        assertFalse(ScaledManhattan.isScored(TaskType.DIGIT_CODE, SegmentFeatures.PASTE_COUNT));
        assertFalse(ScaledManhattan.isScored(TaskType.DIGIT_CODE, AbstractFeatureExtractor.MOUSE_SPEED_MEAN));
        assertTrue(FeatureVector.isCountFeature(P + "wrongCodeCount"));
        assertTrue(FeatureVector.isMillisecondFeature(P + "enterLatencyMs"));

        Events e = new Events().focus(0);
        for (int i = 0; i < 10; i++) {
            e.press(100 + i * 40L, "5", 130 + i * 40L);   // 10 ms aralık
        }
        SegmentSignals.Typing typing = SegmentSignals.of(TaskType.DIGIT_CODE, e.list).typing().get(BankField.CODE);
        assertNotNull(typing);
        assertEquals(10, typing.meanMs(), EPS);
    }

    private FeatureVector extract(List<NewInteractionEvent> events) {
        return extractor.extract(new ExtractionContext(UUID.randomUUID(), TaskType.DIGIT_CODE, START, START + 60_000,
                events, DigitCodeFeatureExtractor.CONTENT));
    }

    private static final class Events {
        final List<NewInteractionEvent> list = new ArrayList<>();

        private Events add(EventType type, long t, String value) {
            list.add(new NewInteractionEvent(type, START + t, value, list.size()));
            return this;
        }

        Events focus(long t) {
            return add(EventType.FOCUS, t, "code");
        }

        Events press(long down, String key, long up) {
            return add(EventType.KEYSTROKE, down, key).add(EventType.KEY_UP, up, key);
        }

        Events type(long t, String digits) {
            for (char c : digits.toCharArray()) {
                press(t, String.valueOf(c), t + 70);
                t += 180;
            }
            return this;
        }

        Events enter(long t) {
            return press(t, "Enter", t + 60);
        }

        Events deletion(long t) {
            return add(EventType.DELETION, t, null).add(EventType.KEY_UP, t + 60, "Backspace");
        }
    }
}
