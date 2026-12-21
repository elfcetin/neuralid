package neuralid.backend.service.risk;

import neuralid.backend.db.ContentLanguage;
import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.MouseLayout;
import neuralid.backend.service.extraction.MouseSignals;
import neuralid.backend.service.extraction.SegmentSignals;
import neuralid.backend.testsupport.MouseSim;
import neuralid.backend.testsupport.MouseSim.Style;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// BOT_MOUSE: neredeyse kusursuz yol VE sabit hız; insan benzeri hareket (kavis, çan biçimli hız) tetiklemez
class BotMouseRuleTest {

    private static final RiskProperties.Rules RULES = RiskEngineTest.DEFAULTS.rules();

    private static List<NewInteractionEvent> events(TaskType segment, Style style, long seed) {
        return switch (segment) {
            case MOUSE_TARGET -> MouseSim.target(style, "mouse", seed).events();
            case MOUSE_SLIDER -> MouseSim.slider(style, "mouse", seed).events();
            case MOUSE_TRACE -> MouseSim.trace(style, "mouse", style == Style.BOT ? 0 : 3, seed).events();
            default -> throw new IllegalArgumentException(segment.name());
        };
    }

    private static List<RiskRule> fired(TaskType segment, List<NewInteractionEvent> events) {
        return PopulationRules.evaluate(segment, SegmentSignals.of(segment, events), RULES).stream()
                .map(RiskReason::rule).toList();
    }

    @ParameterizedTest
    @EnumSource(value = TaskType.class, names = {"MOUSE_TARGET", "MOUSE_SLIDER", "MOUSE_TRACE"})
    void straightConstantSpeedMovementFires(TaskType segment) {
        List<NewInteractionEvent> events = events(segment, Style.BOT, 1);
        MouseSignals signals = MouseSignals.of(segment, events);
        assertTrue(signals.movements() >= 3, "movements " + signals.movements());
        assertTrue(signals.pathErrorPx() < 0.5, "path error " + signals.pathErrorPx());
        assertTrue(signals.speedCv() < 0.1, "cv " + signals.speedCv());
        assertEquals(List.of(RiskRule.BOT_MOUSE), fired(segment, events));
        RiskReason reason = PopulationRules.evaluate(segment, SegmentSignals.of(segment, events), RULES).getFirst();
        assertEquals(400, reason.points());
        assertTrue(reason.text().startsWith(FeatureLabels.segment(segment) + ": İnsan dışı fare hareketi"), reason.text());
        assertTrue(reason.textEn().startsWith(FeatureLabels.segment(segment, ContentLanguage.EN) + ": Non-human mouse movement"), reason.textEn());
    }

    // Birçok tohumla insan benzeri hareket: kural hiç tetiklenmez
    @ParameterizedTest
    @EnumSource(value = TaskType.class, names = {"MOUSE_TARGET", "MOUSE_SLIDER", "MOUSE_TRACE"})
    void humanLikeMovementDoesNotFire(TaskType segment) {
        for (long seed = 1; seed <= 20; seed++) {
            List<NewInteractionEvent> events = events(segment, Style.HUMAN, seed);
            MouseSignals signals = MouseSignals.of(segment, events);
            assertTrue(signals.speedCv() > 0.15 || signals.pathErrorPx() > 2, segment + " cv " + signals.speedCv());
            assertEquals(List.of(), fired(segment, events), segment + " seed " + seed);
        }
    }

    // İki koşul birlikte gerekir: düz ama çan biçimli hız (ya da sabit hız ama kavisli yol) tetiklemez
    @Test
    void bothStraightnessAndConstantSpeedAreRequired() {
        MouseSignals straightHuman = new MouseSignals(14, 0.2, 0.6);
        MouseSignals curvedConstant = new MouseSignals(14, 6.0, 0.02);
        MouseSignals bot = new MouseSignals(14, 0.2, 0.02);
        assertEquals(false, PopulationRules.isBot(straightHuman, RULES.botMouse()));
        assertEquals(false, PopulationRules.isBot(curvedConstant, RULES.botMouse()));
        assertEquals(true, PopulationRules.isBot(bot, RULES.botMouse()));
        // Az hareket: karar verilmez
        assertEquals(false, PopulationRules.isBot(new MouseSignals(2, 0.2, 0.02), RULES.botMouse()));
    }

    @ParameterizedTest
    @CsvSource({"3, 1.0, 0.1, true", "15, 1.0, 0.1, false", "3, 0.1, 0.1, false", "3, 1.0, 0.01, false"})
    void limitsAreConfigurable(int minMovements, double maxPathError, double maxCv, boolean expected) {
        var rule = new RiskProperties.BotMouse(400, minMovements, maxPathError, maxCv);
        assertEquals(expected, PopulationRules.isBot(new MouseSignals(14, 0.2, 0.05), rule));
    }

    // Klavye segmentlerinde fare ölçümü yapılmaz; fare testinde hareket yoksa ölçüm sıfır harekettir
    @Test
    void keyboardSegmentsHaveNoMouseSignals() {
        List<NewInteractionEvent> events = MouseSim.target(Style.BOT, "mouse", 1).events();
        assertNull(SegmentSignals.of(TaskType.LOGIN, events).mouse());
        assertNull(SegmentSignals.of(TaskType.PARAGRAPH, events).mouse());
        assertEquals(List.of(), fired(TaskType.LOGIN, events));
        assertEquals(0, MouseSignals.of(TaskType.MOUSE_TARGET, List.of()).movements());
        assertEquals(List.of(), fired(TaskType.MOUSE_TARGET, List.of(
                new NewInteractionEvent(EventType.TARGET_SHOWN, 0, "0", 0))));
        assertNull(new SegmentSignals(Set.of(), Map.of(), null, 0).mouse());
        assertEquals(10, MouseLayout.TARGETS.size());   // düzen 2 (V13)
    }
}
