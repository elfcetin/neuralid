package neuralid.backend.service.extraction;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Düzen frontend'deki (bank/tests/mouse/mouse.js) ile aynı olmalı: hedefler, slider değerleri ve ölçüleri, çizgi
 * yolunun kontrol noktaları, alan boyutları. Depo düzeni yoksa (yalnızca backend) atlanır.
 */
class MouseLayoutTest {

    private static final Path MOUSE_JS = Path.of("..", "frontend", "src", "bank", "tests", "mouse", "mouse.js");

    private static String block(String js, String name) {
        int start = js.indexOf("export const " + name);
        assertEquals(true, start >= 0, name);
        int end = js.indexOf(";", start);
        return js.substring(start, end);
    }

    private static List<Double> numbers(String text) {
        List<Double> out = new ArrayList<>();
        Matcher m = Pattern.compile("-?\\d+(\\.\\d+)?").matcher(text);
        while (m.find()) {
            out.add(Double.parseDouble(m.group()));
        }
        return out;
    }

    private static double field(String block, String name) {
        Matcher m = Pattern.compile("\\b" + name + ":\\s*(-?\\d+(\\.\\d+)?)").matcher(block);
        assertEquals(true, m.find(), name);
        return Double.parseDouble(m.group(1));
    }

    @Test
    void layoutMatchesTheFrontend() throws IOException {
        assumeTrue(Files.exists(MOUSE_JS), "frontend yok");
        String js = Files.readString(MOUSE_JS);

        String arena = block(js, "ARENA ");
        assertEquals(MouseLayout.ARENA_WIDTH, field(arena, "width"));
        assertEquals(MouseLayout.ARENA_HEIGHT, field(arena, "height"));
        String sliderArena = block(js, "SLIDER_ARENA");
        assertEquals(MouseLayout.SLIDER_ARENA_WIDTH, field(sliderArena, "width"));
        assertEquals(MouseLayout.SLIDER_ARENA_HEIGHT, field(sliderArena, "height"));

        List<Double> targets = numbers(block(js, "TARGETS").replace("export const TARGETS", ""));
        List<Double> expected = new ArrayList<>();
        MouseLayout.TARGETS.forEach(t -> expected.addAll(List.of(t.x(), t.y(), t.d())));
        assertEquals(expected, targets);

        assertEquals(MouseLayout.SLIDER_TARGETS.stream().map(Integer::doubleValue).toList(),
                numbers(block(js, "SLIDER_TARGETS").replace("export const SLIDER_TARGETS", "")));
        String slider = block(js, "SLIDER ");
        assertEquals(MouseLayout.SLIDER_MIN, field(slider, "min"));
        assertEquals(MouseLayout.SLIDER_MAX, field(slider, "max"));
        assertEquals(MouseLayout.SLIDER_TRACK_LEFT, field(slider, "trackLeft"));
        assertEquals(MouseLayout.SLIDER_TRACK_RIGHT, field(slider, "trackRight"));

        List<Double> control = new ArrayList<>();
        for (double[] p : MouseLayout.TRACE_CONTROL) {
            control.add(p[0]);
            control.add(p[1]);
        }
        assertEquals(control, numbers(block(js, "TRACE_CONTROL").replace("export const TRACE_CONTROL", "")));
        String trace = block(js, "TRACE ");
        assertEquals(MouseLayout.TRACE_SAMPLES_PER_SEGMENT, field(trace, "samplesPerSegment"));
        assertEquals(MouseLayout.TRACE_ON_PATH, field(trace, "onPath"));
        assertEquals(MouseLayout.TRACE_LOOK_AHEAD, field(trace, "lookAhead"));
    }

    @Test
    void tracePathPassesThroughTheControlPoints() {
        assertEquals(5 * MouseLayout.TRACE_SAMPLES_PER_SEGMENT + 1, MouseLayout.TRACE_PATH.size());
        for (int i = 0; i < MouseLayout.TRACE_CONTROL.length; i++) {
            MouseLayout.Point p = MouseLayout.TRACE_PATH.get(i * MouseLayout.TRACE_SAMPLES_PER_SEGMENT);
            assertEquals(MouseLayout.TRACE_CONTROL[i][0], p.x(), 1e-9);
            assertEquals(MouseLayout.TRACE_CONTROL[i][1], p.y(), 1e-9);
        }
        assertEquals(List.of(40, 80, 120, 160), MouseLayout.TRACE_CORNERS);
        assertEquals(0, MouseLayout.distanceToPath(MouseLayout.TRACE_PATH.get(57)), 1e-9);
    }

    @Test
    void sliderValueAndPositionAreInverse() {
        assertEquals(0, MouseLayout.sliderValue(40));
        assertEquals(100, MouseLayout.sliderValue(760));
        for (int v = 0; v <= 100; v++) {
            assertEquals(v, MouseLayout.sliderValue(MouseLayout.sliderX(v)));
        }
    }
}
