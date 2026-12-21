package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// NeuralBank segmentleri: alanlara bölme ve LOGIN, DASHBOARD, TRANSFER extractor'ları
class SegmentFeatureExtractorTest {

    private static final long START = 1_700_000_000_000L;
    private static final double EPS = 1e-9;

    private static final List<String> FIELD_FEATURES = List.of(
            "dwellMeanMs", "dwellStdMs", "flightMeanMs", "flightStdMs",
            "totalTypingTimeMs", "pauseCount", "correctionCount");

    private final FeatureExtractorRegistry registry = new FeatureExtractorRegistry(List.of(
            new LoginFeatureExtractor(), new DashboardFeatureExtractor(), new TransferFeatureExtractor()));

    // --- Alanlara bölme --------------------------------------------------------

    @Test
    void eventsBeforeFirstFocusAndAfterUnknownFocusBelongToNoField() {
        FieldEvents fields = FieldEvents.split(new Events()
                .key(100, "LETTER")
                .focus(200, "username").key(300, "LETTER")
                .focus(400, "search").key(500, "LETTER").list);

        assertEquals(List.of(300L), timestamps(fields.visits(BankField.USERNAME).getFirst()));
        assertEquals(1, fields.visits(BankField.USERNAME).size());
        assertTrue(fields.visits(BankField.PASSWORD).isEmpty());
    }

    @Test
    void keyUpGoesToTheFieldWhereTheKeyWasPressed() {
        FieldEvents fields = FieldEvents.split(new Events()
                .focus(0, "username")
                .key(100, "NAVIGATION")         // Tab kullanıcı adında basılır,
                .focus(110, "password")
                .keyUp(180, "NAVIGATION")       // şifre alanında bırakılır
                .key(300, "LETTER").keyUp(380, "LETTER").list);

        assertEquals(List.of(100L, 180L), timestamps(fields.visits(BankField.USERNAME).getFirst()));
        assertEquals(List.of(300L, 380L), timestamps(fields.visits(BankField.PASSWORD).getFirst()));
    }

    @Test
    void strayKeyUpIsNotAttachedToAnOldPress() {
        FieldEvents fields = FieldEvents.split(new Events()
                .focus(0, "username").key(100, "LETTER")    // KEY_UP kaçırılmış
                .focus(200, "password")
                .keyUp(5000, "LETTER").list);               // 4900 ms > MAX_DWELL_MS: atılır

        assertEquals(List.of(100L), timestamps(fields.visits(BankField.USERNAME).getFirst()));
        assertTrue(fields.visits(BankField.PASSWORD).getFirst().isEmpty());
    }

    @Test
    void tabReturnDoesNotSplitTheField() {
        FieldEvents fields = FieldEvents.split(new Events()
                .focus(0, "username").key(100, "LETTER")
                .focus(200, "page").key(300, "LETTER").list);

        assertEquals(1, fields.visits(BankField.USERNAME).size());
        assertEquals(List.of(100L, 300L), timestamps(fields.visits(BankField.USERNAME).getFirst()));
    }

    // --- LOGIN -----------------------------------------------------------------

    @Test
    void loginComputesCodeEntryFeaturesPerField() {
        Events e = new Events()
                .focus(1000, "username")
                .key(1100, "LETTER").keyUp(1180, "LETTER")      // dwell 80
                .key(1300, "DIGIT").keyUp(1400, "DIGIT")        // flight 120, dwell 100
                .focus(2000, "password")
                .key(4000, "LETTER").keyUp(4050, "LETTER")      // dwell 50
                .del(4150).keyUp(4220, "DELETION")              // flight 100, dwell 70
                .key(6720, "LETTER").keyUp(6780, "LETTER");     // 2570 ms ara: duraksama; flight atılır; dwell 60

        FeatureVector v = extract(TaskType.LOGIN, e);

        assertField(v, "user_", 90, 10, 120, 0, 300, 0, 0);
        assertField(v, "pwd_", 60, Math.sqrt(200.0 / 3), 100, 0, 2780, 1, 1);
    }

    @Test
    void loginFieldMatchesCodeEntryExtractor() {
        Events typing = new Events()
                .key(1000, "LETTER").keyUp(1080, "LETTER")
                .key(1200, "DIGIT").keyUp(1300, "DIGIT")
                .del(3500).keyUp(3560, "DELETION")
                .key(3600, "DIGIT").keyUp(3650, "DIGIT");
        Events login = new Events().focus(900, "password");
        typing.list.forEach(x -> login.add(x.eventType(), x.timestamp(), x.value()));

        FeatureVector code = new CodeEntryFeatureExtractor().extract(context(TaskType.CODE_ENTRY, typing));
        FeatureVector v = extract(TaskType.LOGIN, login);

        for (String name : code.names()) {
            assertEquals(code.get(name), v.get("pwd_" + name), EPS, name);
        }
    }

    @Test
    void returningToAFieldDoesNotCountTimeSpentElsewhere() {
        Events e = new Events()
                .focus(0, "username").key(100, "LETTER").keyUp(200, "LETTER")
                .focus(300, "password").key(400, "LETTER").keyUp(450, "LETTER")
                .focus(9000, "username").key(9100, "LETTER").keyUp(9160, "LETTER");

        FeatureVector v = extract(TaskType.LOGIN, e);

        // 100 + 60 ms; aradaki 8,9 sn ne süre ne duraksama ne de flight
        assertField(v, "user_", 80, 20, 0, 0, 160, 0, 0);
    }

    @Test
    void loginCountsPastesAndTabSwitches() {
        Events e = new Events()
                .focus(0, "username").paste(100, "username:3")
                .focus(200, "page")
                .focus(300, "password").paste(400, "password:12")
                .focus(500, "page").focus(600, "page");

        FeatureVector v = extract(TaskType.LOGIN, e);

        assertEquals(2, v.get(SegmentFeatures.PASTE_COUNT), EPS);
        assertEquals(3, v.get(SegmentFeatures.TAB_SWITCH_COUNT), EPS);
    }

    @Test
    void loginFeatureNamesAreFixedAndNeverContainRawKeys() {
        List<String> expected = new ArrayList<>();
        FIELD_FEATURES.forEach(f -> expected.add("user_" + f));
        FIELD_FEATURES.forEach(f -> expected.add("pwd_" + f));
        expected.addAll(List.of("mouseSpeedMean", "mouseSpeedStd", "mouseStraightnessMean",
                "pasteCount", "tabSwitchCount"));

        FeatureVector empty = extract(TaskType.LOGIN, new Events());
        assertArrayEquals(expected.toArray(), empty.names());
        assertArrayEquals(new double[expected.size()], empty.values(), EPS);
        assertArrayEquals(expected.toArray(),
                extract(TaskType.LOGIN, new Events().focus(0, "password").key(100, "x").keyUp(150, "x")).names());
    }

    // --- DASHBOARD -------------------------------------------------------------

    @Test
    void dashboardComputesLatencyMouseAndMenuMoveTime() {
        Events e = new Events()
                .move(START + 1000, "0,0")              // sayfayı okurken: menü hareketine girmez
                .move(START + 1100, "0,100")            // 1.0 px/ms
                .move(START + 4000, "0,0")              // menüye hareket başlar
                .move(START + 4100, "30,40")            // 0.5
                .move(START + 4200, "60,80")            // 0.5; parça dümdüz
                .pause(START + 4450, 4450)
                .click(START + 4450, "menu-transfer");

        FeatureVector v = extract(TaskType.DASHBOARD, e);

        assertArrayEquals(new String[]{"firstActionLatencyMs", "mouseSpeedMean", "mouseSpeedStd",
                "mouseStraightnessMean", "targetMoveTimeMeanMs", "tabSwitchCount"}, v.names());
        assertEquals(4450, v.get(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS), EPS);
        assertEquals(2.0 / 3, v.get(AbstractFeatureExtractor.MOUSE_SPEED_MEAN), EPS);
        assertEquals(1.0, v.get(AbstractFeatureExtractor.MOUSE_STRAIGHTNESS_MEAN), EPS);
        assertEquals(450, v.get(MouseFeatureExtractor.TARGET_MOVE_TIME_MEAN_MS), EPS);
        assertEquals(0, v.get(SegmentFeatures.TAB_SWITCH_COUNT), EPS);
    }

    @Test
    void menuMoveTimeAveragesMenuClicksAndSkipsOthers() {
        Events e = new Events()
                .move(1000, "0,0").move(1100, "10,0").click(1200, "menu-cards")     // 200
                .move(1250, "20,0").click(1300, "DIV")                              // menü değil
                .click(1400, "menu-settings")                                       // önünde hareket yok: atlanır
                .move(1500, "30,0").click(1900, "menu-transfer");                   // 400

        assertEquals(300, extract(TaskType.DASHBOARD, e).get(MouseFeatureExtractor.TARGET_MOVE_TIME_MEAN_MS), EPS);
        assertEquals(0, extract(TaskType.DASHBOARD, new Events())
                .get(MouseFeatureExtractor.TARGET_MOVE_TIME_MEAN_MS), EPS);
    }

    @Test
    void tabReturnIsNotTheFirstAction() {
        Events e = new Events()
                .focus(START + 500, "page")
                .click(START + 900, "menu-transfer");

        FeatureVector v = extract(TaskType.DASHBOARD, e);

        assertEquals(900, v.get(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS), EPS);
        assertEquals(1, v.get(SegmentFeatures.TAB_SWITCH_COUNT), EPS);
    }

    // --- TRANSFER --------------------------------------------------------------

    @Test
    void transferComputesCategoryFeaturesPerField() {
        Events e = new Events()
                .focus(0, "recipient")
                .key(100, "LETTER").keyUp(180, "LETTER")
                .key(250, "LETTER").keyUp(330, "LETTER")    // L→L 70
                .key(430, "SPACE").keyUp(500, "SPACE")      // L→SP 100
                .key(620, "LETTER").keyUp(700, "LETTER")    // SP→L 120
                .focus(1000, "iban")
                .key(1100, "LETTER")
                .key(1200, "LETTER")                        // üst üste basış: L→L 1200 − 1220 = −20
                .keyUp(1220, "LETTER").keyUp(1280, "LETTER")
                .key(1330, "DIGIT").keyUp(1400, "DIGIT")    // L→D 50
                .key(1460, "DIGIT").keyUp(1500, "DIGIT")    // D→D 60
                .del(1600).keyUp(1650, "DELETION")          // çifti bozar
                .key(1700, "DIGIT").keyUp(1760, "DIGIT")
                .focus(2000, "amount")
                .key(2100, "DIGIT").keyUp(2150, "DIGIT")
                .key(2240, "DIGIT").keyUp(2300, "DIGIT");   // D→D 90

        FeatureVector v = extract(TaskType.TRANSFER, e);

        assertEquals(70, v.get("rcpt_flight_LETTER_LETTER"), EPS);
        assertEquals(100, v.get("rcpt_flight_LETTER_SPACE"), EPS);
        assertEquals(120, v.get("rcpt_flight_SPACE_LETTER"), EPS);
        assertEquals(290.0 / 3, v.get("rcpt_flightMeanMs"), EPS);
        assertEquals(-20, v.get("iban_flight_LETTER_LETTER"), EPS);
        assertEquals(50, v.get("iban_flight_LETTER_DIGIT"), EPS);
        assertEquals(60, v.get("iban_flight_DIGIT_DIGIT"), EPS);
        assertEquals(1, v.get("iban_correctionCount"), EPS);
        assertEquals(660, v.get("iban_totalTypingTimeMs"), EPS);
        assertField(v, "amt_", 55, 5, 90, 0, 200, 0, 0);
        assertEquals(90, v.get("amt_flight_DIGIT_DIGIT"), EPS);
        assertField(v, "desc_", 0, 0, 0, 0, 0, 0, 0);
    }

    @Test
    void transferDescriptionUsesRawKeysPerCharacterAndPair() {
        Events e = new Events()
                .focus(0, "iban").key(10, "a").keyUp(60, "a")       // başka alan: desc_'e girmez
                .focus(100, "description")
                .key(150, "Shift")
                .key(200, "A").keyUp(240, "Shift").keyUp(280, "a")  // dwell a 80
                .key(310, "r").keyUp(370, "r")                      // a→r 30, dwell r 60
                .key(420, "a").keyUp(520, "a")                      // r→a 50, dwell a 100
                .key(560, "ş").keyUp(630, "ş");                     // a→ş metinde yok; dwell ş 70

        FeatureVector v = extract(TaskType.TRANSFER, e);

        assertEquals(90, v.get("desc_dwell_a"), EPS);
        assertEquals(60, v.get("desc_dwell_r"), EPS);
        assertEquals(70, v.get("desc_dwell_ş"), EPS);
        assertEquals(30, v.get("desc_flight_a_r"), EPS);
        assertEquals(50, v.get("desc_flight_r_a"), EPS);
        assertEquals(0, v.get("desc_flight_a_l"), EPS);
        assertFalse(Arrays.asList(v.names()).contains("desc_flight_a_ş"));
    }

    @Test
    void transferVectorHasFixedNamesAndOnlyDescriptionHasCharacterFeatures() {
        FeatureVector v = extract(TaskType.TRANSFER, new Events());

        // alıcı 7+3, IBAN 7+3, tutar 7+1, açıklama 7 + 14 karakter + 29 çift, fare 3, sayım 2
        assertEquals(10 + 10 + 8 + 50 + 3 + 2, v.names().length);
        assertEquals(43, Arrays.stream(v.names())
                .filter(n -> n.startsWith("desc_dwell_") || n.startsWith("desc_flight_")).count());
        assertTrue(Arrays.stream(v.names()).noneMatch(n -> n.matches("(rcpt|iban|amt)_dwell_.*")));
        assertArrayEquals(new double[v.names().length], v.values(), EPS);

        Events typed = new Events().focus(0, "iban").paste(50, "iban:26").focus(100, "page")
                .focus(200, "description").key(300, "k").keyUp(350, "k");
        FeatureVector t = extract(TaskType.TRANSFER, typed);
        assertArrayEquals(v.names(), t.names());
        assertEquals(1, t.get(SegmentFeatures.PASTE_COUNT), EPS);
        assertEquals(1, t.get(SegmentFeatures.TAB_SWITCH_COUNT), EPS);
    }

    // --- Yardımcılar -------------------------------------------------------

    private static void assertField(FeatureVector v, String prefix, double... expected) {
        for (int i = 0; i < expected.length; i++) {
            String name = prefix + FIELD_FEATURES.get(i);
            assertEquals(expected[i], v.get(name), EPS, name);
        }
    }

    private static List<Long> timestamps(List<NewInteractionEvent> events) {
        return events.stream().map(NewInteractionEvent::timestamp).toList();
    }

    private static ExtractionContext context(TaskType type, Events events) {
        return new ExtractionContext(UUID.randomUUID(), type, START, START, events.list, "NeuralBank");
    }

    private FeatureVector extract(TaskType type, Events events) {
        return registry.forTaskType(type).extract(context(type, events));
    }

    private static final class Events {
        private final List<NewInteractionEvent> list = new ArrayList<>();

        Events key(long ts, String key) { return add(EventType.KEYSTROKE, ts, key); }
        Events keyUp(long ts, String key) { return add(EventType.KEY_UP, ts, key); }
        Events del(long ts) { return add(EventType.DELETION, ts, null); }
        Events pause(long ts, long gap) { return add(EventType.PAUSE, ts, String.valueOf(gap)); }
        Events click(long ts, String target) { return add(EventType.MOUSE_CLICK, ts, target); }
        Events move(long ts, String xy) { return add(EventType.MOUSE_MOVE, ts, xy); }
        Events focus(long ts, String field) { return add(EventType.FOCUS, ts, field); }
        Events paste(long ts, String value) { return add(EventType.PASTE, ts, value); }

        private Events add(EventType type, long ts, String value) {
            list.add(new NewInteractionEvent(type, ts, value, list.size()));
            return this;
        }
    }
}
