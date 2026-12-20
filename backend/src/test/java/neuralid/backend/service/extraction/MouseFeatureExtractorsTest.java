package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.verification.ScaledManhattan;
import neuralid.backend.testsupport.MouseSim;
import neuralid.backend.testsupport.MouseSim.Style;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Fare testlerinin extractor'ları: MouseSim'in bilinen parametreli hareketleri geri ölçülür
class MouseFeatureExtractorsTest {

    private static FeatureVector extract(FeatureExtractor extractor, List<NewInteractionEvent> events) {
        long start = events.getFirst().timestamp();
        long end = events.getLast().timestamp();
        return extractor.extract(new ExtractionContext(UUID.randomUUID(), extractor.supportedTaskType(),
                start, end, events));
    }

    // Vektördeki her özellik testin önekini taşır ve tabanı tanımlı: sayım, ms ya da sürekli
    private static void assertNamesAndFloors(FeatureVector vector, String prefix, TaskType type) {
        for (String name : vector.names()) {
            assertTrue(name.startsWith(prefix), name);
            assertTrue(ScaledManhattan.isScored(type, name), name);
            if (name.endsWith("Count")) {
                assertTrue(FeatureVector.isCountFeature(name), name);
                assertEquals(ScaledManhattan.COUNT_MAD_FLOOR, ScaledManhattan.effectiveMad(name, 0, 0));
            } else if (name.endsWith("Ms")) {
                assertTrue(FeatureVector.isMillisecondFeature(name), name);
                assertEquals(ScaledManhattan.MS_MAD_FLOOR, ScaledManhattan.effectiveMad(name, 0, 0));
            } else {
                assertFalse(FeatureVector.isCountFeature(name), name);
                assertFalse(FeatureVector.isMillisecondFeature(name), name);
            }
        }
    }

    @Nested
    class Target {
        private final TargetFeatureExtractor extractor = new TargetFeatureExtractor();

        @Test
        void measuresFittsSlopeTimesAndClicks() {
            FeatureVector v = extract(extractor, MouseSim.target(Style.HUMAN, "mouse", 1).events());
            // Hareket süresi = 100 (önceki basılı tutma) + 200 + 150·ID + 80 (duraksama)
            assertEquals(150, v.get(TargetFeatureExtractor.FITTS_SLOPE_MS), 3);
            assertEquals(380, v.get(TargetFeatureExtractor.FITTS_INTERCEPT_MS), 8);
            assertEquals(100, v.get(TargetFeatureExtractor.CLICK_HOLD_MEDIAN_MS));
            // Varıştan sonra 80 ms; minimum-jerk'in son yavaş örnekleri de duruş sayılır
            double pause = v.get(TargetFeatureExtractor.PRE_CLICK_PAUSE_MEDIAN_MS);
            assertTrue(pause >= 80 && pause < 160, "pause " + pause);
            // Tek, çan biçimli hareket: alt hareket 1; kavisli yol: verim 1'in biraz altında
            assertEquals(1.0, v.get(TargetFeatureExtractor.SUBMOVEMENTS_MEAN));
            double efficiency = v.get(TargetFeatureExtractor.PATH_EFFICIENCY_MEAN);
            assertTrue(efficiency > 0.9 && efficiency < 0.99, "efficiency " + efficiency);
            assertTrue(v.get(TargetFeatureExtractor.PEAK_SPEED_MEAN) > 0.5);
            assertEquals(0, v.get(TargetFeatureExtractor.OVERSHOOT_COUNT));
            assertEquals(0, v.get(TargetFeatureExtractor.MISS_COUNT));
            assertNamesAndFloors(v, TargetFeatureExtractor.PREFIX, TaskType.MOUSE_TARGET);
        }

        @Test
        void straightConstantSpeedPathIsFullyEfficient() {
            FeatureVector v = extract(extractor, MouseSim.target(Style.BOT, "mouse", 1).events());
            assertTrue(v.get(TargetFeatureExtractor.PATH_EFFICIENCY_MEAN) > 0.999);
        }

        // Hedefi geçip geri dönen ve iki parçalı (ana + düzeltme) hareket; dışarı basış
        @Test
        void countsOvershootSubmovementsAndMisses() {
            MouseLayout.Target t0 = MouseLayout.TARGETS.get(0);
            MouseLayout.Target t1 = MouseLayout.TARGETS.get(1);
            MouseSim sim = new MouseSim(MouseLayout.ARENA_WIDTH, MouseLayout.ARENA_HEIGHT, 0, 7);
            sim.add(EventType.TARGET_SHOWN, 0).pointer(EventType.POINTER_DOWN, t0.x(), t0.y())
                    .add(EventType.TARGET_HIT, 0).add(EventType.TARGET_SHOWN, 1).pause(90)
                    .pointer(EventType.POINTER_UP, t0.x(), t0.y());
            double beyondX = t1.x() + (t1.x() - t0.x()) * 0.2;
            double beyondY = t1.y() + (t1.y() - t0.y()) * 0.2;
            sim.stroke(Style.HUMAN, t0.x(), t0.y(), beyondX, beyondY, 400, 8, 0, 0);
            sim.pause(150);
            sim.stroke(Style.HUMAN, beyondX, beyondY, t1.x(), t1.y(), 250, 8, 0, 0);
            sim.pause(60).pointer(EventType.POINTER_DOWN, t1.x() + 40, t1.y()).add(EventType.TARGET_MISS, 1)
                    .pause(80).pointer(EventType.POINTER_UP, t1.x() + 40, t1.y());
            sim.pause(60).pointer(EventType.POINTER_DOWN, t1.x(), t1.y()).add(EventType.TARGET_HIT, 1)
                    .pause(70).pointer(EventType.POINTER_UP, t1.x(), t1.y());

            FeatureVector v = extract(extractor, sim.events());
            assertEquals(1, v.get(TargetFeatureExtractor.OVERSHOOT_COUNT));
            assertEquals(2, v.get(TargetFeatureExtractor.SUBMOVEMENTS_MEAN));
            assertEquals(1, v.get(TargetFeatureExtractor.MISS_COUNT));
            assertEquals(70, v.get(TargetFeatureExtractor.CLICK_HOLD_MEDIAN_MS));
        }

        @Test
        void noEventsGiveZeros() {
            FeatureVector v = extractor.extract(new ExtractionContext(UUID.randomUUID(), TaskType.MOUSE_TARGET, 0, 0,
                    List.of()));
            for (double value : v.values()) {
                assertEquals(0, value);
            }
        }

        @Test
        void fitLineRecoversSlopeAndIntercept() {
            double[] fit = TargetFeatureExtractor.fitLine(List.of(1.0, 2.0, 3.0), List.of(250.0, 400.0, 550.0));
            assertEquals(100, fit[0], 1e-9);
            assertEquals(150, fit[1], 1e-9);
            assertEquals(List.of(7.0, 0.0), List.of(TargetFeatureExtractor.fitLine(List.of(2.0, 2.0),
                    List.of(6.0, 8.0))[0], TargetFeatureExtractor.fitLine(List.of(2.0), List.of(7.0))[1]));
        }
    }

    @Nested
    class Slider {
        private final SliderFeatureExtractor extractor = new SliderFeatureExtractor();

        @Test
        void measuresOvershootCorrectionsAndFinalAdjustment() {
            FeatureVector v = extract(extractor, MouseSim.slider(Style.HUMAN, "mouse", 2).events());
            // Her denemede hedef 4 birim aşılıp geri gelinir
            int trials = MouseLayout.SLIDER_TARGETS.size();
            assertEquals(trials, v.get(SliderFeatureExtractor.OVERSHOOT_COUNT));
            assertTrue(v.get(SliderFeatureExtractor.REVERSAL_COUNT) >= trials);
            // Yalnızca ilk denemede bıraktıktan sonra yeniden tutma
            assertEquals(1, v.get(SliderFeatureExtractor.POST_RELEASE_CORRECTION_COUNT));
            // Son değerler hedefte
            assertEquals(0, v.get(SliderFeatureExtractor.FINAL_ERROR_MEAN));
            double toFinal = v.get(SliderFeatureExtractor.TIME_TO_FINAL_MEAN_MS);
            assertTrue(toFinal > 1000 && toFinal < 2500, "toFinal " + toFinal);
            double ratio = v.get(SliderFeatureExtractor.TIME_TO_PEAK_RATIO_MEAN);
            assertTrue(ratio > 0.1 && ratio < 0.6, "peak ratio " + ratio);
            assertTrue(v.get(SliderFeatureExtractor.DRAG_PEAK_SPEED_MEAN) > v.get(SliderFeatureExtractor.DRAG_SPEED_MEAN));
            assertNamesAndFloors(v, SliderFeatureExtractor.PREFIX, TaskType.MOUSE_SLIDER);
        }

        @Test
        void directDragHasNoOvershootOrCorrection() {
            FeatureVector v = extract(extractor, MouseSim.slider(Style.BOT, "mouse", 2).events());
            assertEquals(0, v.get(SliderFeatureExtractor.OVERSHOOT_COUNT));
            assertEquals(0, v.get(SliderFeatureExtractor.REVERSAL_COUNT));
            assertEquals(0, v.get(SliderFeatureExtractor.POST_RELEASE_CORRECTION_COUNT));
            assertEquals(0, v.get(SliderFeatureExtractor.FINAL_ERROR_MEAN));
        }

        @Test
        void overshootsAndReversalsFromValueSequences() {
            assertEquals(1, SliderFeatureExtractor.overshoots(List.of(0, 40, 55, 52, 50), 50));
            assertEquals(2, SliderFeatureExtractor.overshoots(List.of(0, 55, 45, 52, 50), 50));
            assertEquals(0, SliderFeatureExtractor.overshoots(List.of(0, 30, 50), 50));
            // Hedefin üstünden başlayan (sola sürükleme)
            assertEquals(1, SliderFeatureExtractor.overshoots(List.of(80, 40, 47), 45));
            assertEquals(2, SliderFeatureExtractor.reversals(List.of(0, 30, 55, 50, 49, 53)));
            // 1 birimlik geri gidiş titreme sayılır
            assertEquals(0, SliderFeatureExtractor.reversals(List.of(0, 30, 29, 50)));
        }
    }

    @Nested
    class Trace {
        private final TraceFeatureExtractor extractor = new TraceFeatureExtractor();

        @Test
        void measuresDeviationCorrectionsAndCornerSlowdown() {
            FeatureVector v = extract(extractor, MouseSim.trace(Style.HUMAN, "mouse", 3, 3).events());
            double rms = v.get(TraceFeatureExtractor.DEVIATION_RMS);
            assertTrue(rms > 1.5 && rms < 5, "rms " + rms);
            assertEquals(14, v.get(TraceFeatureExtractor.DEVIATION_MAX), 1.0);
            assertEquals(1, v.get(TraceFeatureExtractor.CORRECTION_COUNT));
            // Köşelerde yarı hız
            double corner = v.get(TraceFeatureExtractor.CORNER_SPEED_RATIO);
            assertTrue(corner > 0.35 && corner < 0.75, "corner ratio " + corner);
            assertTrue(v.get(TraceFeatureExtractor.DURATION_MS) > 1000);
            assertTrue(v.get(TraceFeatureExtractor.SPEED_CV) > 0.1);
            assertNamesAndFloors(v, TraceFeatureExtractor.PREFIX, TaskType.MOUSE_TRACE);
        }

        @Test
        void exactConstantSpeedTraceHasNoDeviation() {
            FeatureVector v = extract(extractor, MouseSim.trace(Style.BOT, "mouse", 0, 3).events());
            assertTrue(v.get(TraceFeatureExtractor.DEVIATION_RMS) < 0.2);
            assertEquals(0.5, v.get(TraceFeatureExtractor.SPEED_MEAN), 0.03);
            assertEquals(0, v.get(TraceFeatureExtractor.CORRECTION_COUNT));
            assertEquals(1.0, v.get(TraceFeatureExtractor.CORNER_SPEED_RATIO), 0.1);
        }

        // Erken bırakılan iz: bırakılan ara süreye girmez
        @Test
        void releasePauseIsNotCounted() {
            MouseLayout.Point a = MouseLayout.TRACE_PATH.get(0);
            MouseLayout.Point b = MouseLayout.TRACE_PATH.get(10);
            MouseLayout.Point c = MouseLayout.TRACE_PATH.get(20);
            MouseSim sim = new MouseSim(MouseLayout.ARENA_WIDTH, MouseLayout.ARENA_HEIGHT, 0, 1);
            sim.pointer(EventType.POINTER_DOWN, a.x(), a.y()).add(EventType.TRACE_START, 0);
            sim.stroke(Style.BOT, a.x(), a.y(), b.x(), b.y(), 300, 10, 0, 0);
            sim.add(EventType.TRACE_RELEASE, 10).pointer(EventType.POINTER_UP, b.x(), b.y());
            sim.pause(5000);
            sim.pointer(EventType.POINTER_DOWN, b.x(), b.y()).add(EventType.TRACE_START, 10);
            sim.stroke(Style.BOT, b.x(), b.y(), c.x(), c.y(), 300, 10, 0, 0);
            sim.add(EventType.TRACE_END, 20);
            assertEquals(600, extract(extractor, sim.events()).get(TraceFeatureExtractor.DURATION_MS));
        }
    }

    @Test
    void extractorsAreRegisteredForTheirTypes() {
        FeatureExtractorRegistry registry = new FeatureExtractorRegistry(List.of(new TargetFeatureExtractor(),
                new SliderFeatureExtractor(), new TraceFeatureExtractor()));
        for (var entry : Map.of(TaskType.MOUSE_TARGET, TargetFeatureExtractor.class,
                TaskType.MOUSE_SLIDER, SliderFeatureExtractor.class,
                TaskType.MOUSE_TRACE, TraceFeatureExtractor.class).entrySet()) {
            assertEquals(entry.getValue(), registry.forTaskType(entry.getKey()).getClass());
        }
    }

    // Klavye segmentlerinde fare testi özellikleri, fare segmentlerinde klavye özellikleri skora girmez
    @Test
    void mouseAndKeyboardFeaturesAreScoredOnlyInTheirOwnSegments() {
        for (TaskType keyboard : List.of(TaskType.LOGIN, TaskType.PARAGRAPH, TaskType.TYPING)) {
            assertFalse(ScaledManhattan.isScored(keyboard, TargetFeatureExtractor.MOVE_TIME_MEAN_MS), keyboard.name());
            assertFalse(ScaledManhattan.isScored(keyboard, TraceFeatureExtractor.DEVIATION_RMS), keyboard.name());
        }
        for (TaskType mouse : List.of(TaskType.MOUSE_TARGET, TaskType.MOUSE_SLIDER, TaskType.MOUSE_TRACE)) {
            assertFalse(ScaledManhattan.isScored(mouse, AbstractFeatureExtractor.DWELL_MEAN_MS), mouse.name());
            assertFalse(ScaledManhattan.isScored(mouse, AbstractFeatureExtractor.FLIGHT_MEAN_MS), mouse.name());
            assertFalse(ScaledManhattan.isScored(mouse, "para_flightMeanMs"), mouse.name());
            assertFalse(ScaledManhattan.isScored(mouse, SegmentFeatures.PASTE_COUNT), mouse.name());
            assertFalse(ScaledManhattan.isScored(mouse, AbstractFeatureExtractor.MOUSE_SPEED_MEAN), mouse.name());
        }
        // Bir fare testinin özelliği başka bir fare testinde de skorlanmaz
        assertFalse(ScaledManhattan.isScored(TaskType.MOUSE_SLIDER, TargetFeatureExtractor.MOVE_TIME_MEAN_MS));
        assertTrue(ScaledManhattan.isScored(TaskType.MOUSE_TARGET, TargetFeatureExtractor.MOVE_TIME_MEAN_MS));
    }
}
