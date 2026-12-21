package neuralid.backend.service.risk;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.SegmentSignals;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static neuralid.backend.db.EventType.DELETION;
import static neuralid.backend.db.EventType.FOCUS;
import static neuralid.backend.db.EventType.KEYSTROKE;
import static neuralid.backend.db.EventType.KEY_UP;
import static neuralid.backend.db.EventType.PASTE;
import static neuralid.backend.service.risk.RiskRule.BOT_TYPING;
import static neuralid.backend.service.risk.RiskRule.PASSWORD_HESITATION;
import static neuralid.backend.service.risk.RiskRule.PASTE_IN_TEST;
import static neuralid.backend.service.risk.RiskRule.PASTE_PASSWORD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PopulationRulesTest {

    private static final RiskProperties.Rules RULES = RiskEngineTest.DEFAULTS.rules();

    private static NewInteractionEvent e(EventType type, long at, String value) {
        return new NewInteractionEvent(type, at, value, 0);
    }

    private static List<RiskReason> evaluate(List<NewInteractionEvent> events, RiskProperties.Rules rules) {
        return evaluate(TaskType.LOGIN, events, rules);
    }

    private static List<RiskReason> evaluate(TaskType segment, List<NewInteractionEvent> events,
                                             RiskProperties.Rules rules) {
        return PopulationRules.evaluate(segment, SegmentSignals.of(segment, events), rules);
    }

    private static List<RiskRule> fired(List<NewInteractionEvent> events) {
        return evaluate(events, RULES).stream().map(RiskReason::rule).toList();
    }

    // Testlerde (LOGIN dışı) alan ne olursa olsun yapıştırma
    private static List<RiskRule> firedInTest(List<NewInteractionEvent> events) {
        return evaluate(TaskType.TRANSFER, events, RULES).stream().map(RiskReason::rule).toList();
    }

    // Alana odaklanıp flight'ları verilen sürelerle yazma (her tuş 80 ms basılı)
    private static List<NewInteractionEvent> typing(String field, long... flights) {
        List<NewInteractionEvent> events = new ArrayList<>();
        events.add(e(FOCUS, 0, field));
        long t = 100;
        for (int i = 0; i <= flights.length; i++) {
            events.add(e(KEYSTROKE, t, "LETTER"));
            events.add(e(KEY_UP, t + 80, "LETTER"));
            t += 80 + (i < flights.length ? flights[i] : 0);
        }
        return events;
    }

    private static long[] repeat(int n, long... pattern) {
        long[] result = new long[n];
        for (int i = 0; i < n; i++) {
            result[i] = pattern[i % pattern.length];
        }
        return result;
    }

    static Stream<Arguments> cases() {
        return Stream.of(
                Arguments.of("olay yok", List.of(), List.of()),
                // Yapıştırma
                Arguments.of("şifreye yapıştırma", List.of(e(PASTE, 0, "password:12")), List.of(PASTE_PASSWORD)),
                Arguments.of("iki kez yapıştırma tek puan",
                        List.of(e(PASTE, 0, "password:12"), e(PASTE, 9, "password:12")), List.of(PASTE_PASSWORD)),
                Arguments.of("girişte IBAN'a yapıştırma artık kural değil", List.of(e(PASTE, 0, "iban:26")), List.of()),
                Arguments.of("başka alana yapıştırma",
                        List.of(e(PASTE, 0, "username:3"), e(PASTE, 1, "amount:3"), e(PASTE, 2, null)), List.of()),
                // Yazma hızı; değişim katsayısı büyük tutulur (0.5 civarı)
                Arguments.of("ortalama 24.5 ms", typing("password", repeat(8, 12, 37)), List.of(BOT_TYPING)),
                Arguments.of("ortalama tam 25 ms", typing("password", repeat(8, 12, 38)), List.of()),
                Arguments.of("7 flight yetmez", typing("password", repeat(7, 10)), List.of()),
                Arguments.of("aynı anda basılan tuşlar (flight 0)", typing("iban", repeat(8, 0)), List.of(BOT_TYPING)),
                // Düzenlilik: 100 ± d → değişim katsayısı d / 100
                Arguments.of("değişim katsayısı 0.07", typing("username", repeat(8, 93, 107)), List.of(BOT_TYPING)),
                Arguments.of("değişim katsayısı tam 0.08", typing("username", repeat(8, 92, 108)), List.of()),
                Arguments.of("insan ritmi", typing("username", 90, 140, 60, 210, 120, 75, 160, 100), List.of()),
                Arguments.of("flight'lar alanlar arasında toplanmaz",
                        Stream.concat(typing("username", repeat(5, 10)).stream(),
                                typing("password", repeat(5, 10)).stream()).toList(), List.of()),
                // Tereddüt
                Arguments.of("tam 5000 ms", List.of(e(FOCUS, 0, "password"), e(KEYSTROKE, 5000, "LETTER")), List.of()),
                Arguments.of("5001 ms", List.of(e(FOCUS, 0, "password"), e(KEYSTROKE, 5001, "LETTER")),
                        List.of(PASSWORD_HESITATION)),
                Arguments.of("ilk tuş silme", List.of(e(FOCUS, 0, "password"), e(DELETION, 6000, null)),
                        List.of(PASSWORD_HESITATION)),
                Arguments.of("başka alandaki bekleme sayılmaz",
                        List.of(e(FOCUS, 0, "username"), e(KEYSTROKE, 9000, "LETTER")), List.of()),
                Arguments.of("başka alana gidip dönünce süre baştan",
                        List.of(e(FOCUS, 0, "password"), e(FOCUS, 4000, "username"), e(FOCUS, 8000, "password"),
                                e(KEYSTROKE, 9000, "LETTER")), List.of()),
                Arguments.of("başka sekmeye bakıp dönünce süre ilk odaktan",
                        List.of(e(FOCUS, 0, "password"), e(FOCUS, 5500, "password"), e(FOCUS, 5500, "page"),
                                e(KEYSTROKE, 6000, "LETTER")), List.of(PASSWORD_HESITATION)),
                Arguments.of("Tab yazmaya başlamak değildir",
                        List.of(e(FOCUS, 0, "password"), e(KEYSTROKE, 9000, "NAVIGATION")), List.of()),
                Arguments.of("bekleyip yapıştırma yalnızca yapıştırma sayılır",
                        List.of(e(FOCUS, 0, "password"), e(PASTE, 9000, "password:12"),
                                e(KEYSTROKE, 9500, "LETTER")), List.of(PASTE_PASSWORD)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void firesRules(String name, List<NewInteractionEvent> events, List<RiskRule> expected) {
        assertEquals(expected, fired(events));
    }

    @Test
    void pasteInTestFiresOnceForAnyFieldOutsideLogin() {
        assertEquals(List.of(PASTE_IN_TEST), firedInTest(List.of(e(PASTE, 0, "answer:4"))));
        assertEquals(List.of(PASTE_IN_TEST), firedInTest(List.of(e(PASTE, 0, null), e(PASTE, 5, "iban:26"))));
        assertEquals(List.of(), firedInTest(List.of(e(FOCUS, 0, "answer"))));
        // Şifre alanı testte yoktur ama olursa iki kural da tetiklenir
        assertEquals(List.of(PASTE_PASSWORD, PASTE_IN_TEST), firedInTest(List.of(e(PASTE, 0, "password:12"))));

        RiskReason reason = evaluate(TaskType.TRANSFER, List.of(e(PASTE, 0, "a:1"), e(PASTE, 1, "b:1")), RULES)
                .getFirst();
        assertEquals(150, reason.points());
        assertEquals("Transfer: Testte yapıştırma yapıldı (2 kez)", reason.text());
    }

    @Test
    void reasonsCarryConfiguredPointsAndReadableText() {
        List<NewInteractionEvent> events = new ArrayList<>(typing("username", repeat(8, 10)));
        events.addAll(List.of(e(FOCUS, 10_000, "password"), e(KEYSTROKE, 19_200, "LETTER"),
                e(PASTE, 19_300, "password:12"), e(PASTE, 19_400, "iban:26")));

        List<RiskReason> reasons = evaluate(events, RULES);

        assertEquals(List.of(350, 400, 150), reasons.stream().map(RiskReason::points).toList());
        assertEquals("Giriş: Bot gibi hızlı ya da aşırı düzenli yazma: Kullanıcı adı (tuşlar arası ortalama 10 ms, değişkenlik %0)",
                reasons.get(1).text());
        assertEquals("Giriş: Şifreye başlamadan 9,2 sn beklendi", reasons.get(2).text());
        assertTrue(reasons.stream().allMatch(r -> r.kind() == RiskReason.Kind.RULE && r.segments().equals(List.of(TaskType.LOGIN))));
    }

    // Sınırlar ayarlardan okunur: aynı olaylar, farklı ayar
    @ParameterizedTest
    @CsvSource({"8, 25, 5000, 1", "9, 25, 5000, 0", "8, 10, 5000, 0", "8, 25, 99, 2", "8, 25, 100, 1"})
    void limitsAreConfigurable(int minFlights, double maxMeanMs, long minMs, int expected) {
        var rules = new RiskProperties.Rules(new RiskProperties.PastePassword(1), new RiskProperties.PasteInTest(2),
                new RiskProperties.BotTyping(3, minFlights, maxMeanMs, 0.0), new RiskProperties.PasswordHesitation(4, minMs),
                new RiskProperties.BotMouse(5, 3, 1.0, 0.1));
        // 8 flight, ortalama 10 ms; ilk tuş odaktan 100 ms sonra
        assertEquals(expected, evaluate(typing("password", repeat(8, 5, 15)), rules).size(),
                Arrays.toString(new Object[]{minFlights, maxMeanMs, minMs}));
    }
}
