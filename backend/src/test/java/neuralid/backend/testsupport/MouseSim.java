package neuralid.backend.testsupport;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.service.extraction.MouseLayout;
import neuralid.backend.service.extraction.MouseLayout.Point;
import neuralid.backend.service.extraction.MouseLayout.Target;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Testler için fare testi olayları: frontend recorder.js'in ürettiği biçimde (konum alana göre 0–1, 4 ondalık;
 * zaman tam sayı ms). İnsan benzeri hareket: minimum-jerk hız profili (çan biçimli), hafif kavis ve küçük titreme.
 * Bot benzeri: dümdüz yol, sabit hız, titreme yok.
 */
public final class MouseSim {

    public enum Style { HUMAN, BOT }

    private final List<NewInteractionEvent> events = new ArrayList<>();
    private final double width;
    private final double height;
    private final Random random;
    private long t;
    private int seq;

    public MouseSim(double width, double height, long start, long seed) {
        this.width = width;
        this.height = height;
        this.t = start;
        this.random = new Random(seed);
    }

    public List<NewInteractionEvent> events() {
        return List.copyOf(events);
    }

    public long time() {
        return t;
    }

    public MouseSim pause(long ms) {
        t += ms;
        return this;
    }

    public MouseSim add(EventType type, Object value) {
        events.add(new NewInteractionEvent(type, t, value == null ? null : String.valueOf(value), seq++));
        return this;
    }

    public MouseSim pointer(EventType type, double x, double y) {
        return add(type, String.format(Locale.ROOT, "%.4f,%.4f", x / width, y / height));
    }

    public MouseSim move(double x, double y) {
        return pointer(EventType.POINTER_MOVE, x, y);
    }

    /**
     * (x0, y0) → (x1, y1), durationMs içinde, dtMs aralıkla örnek. HUMAN: minimum-jerk profili, yolun ortasında
     * bow px kavis, ±jitter px titreme. BOT: sabit hız, dümdüz.
     */
    public MouseSim stroke(Style style, double x0, double y0, double x1, double y1, long durationMs, long dtMs,
                           double bow, double jitter) {
        long start = t;
        double dx = x1 - x0;
        double dy = y1 - y0;
        double len = Math.hypot(dx, dy);
        double nx = len == 0 ? 0 : -dy / len;
        double ny = len == 0 ? 0 : dx / len;
        for (long e = dtMs; e <= durationMs; e += dtMs) {
            double tau = (double) e / durationMs;
            double s = style == Style.BOT ? tau : 10 * Math.pow(tau, 3) - 15 * Math.pow(tau, 4) + 6 * Math.pow(tau, 5);
            double side = style == Style.BOT ? 0 : bow * Math.sin(Math.PI * s);
            double jx = style == Style.BOT || e == durationMs ? 0 : (random.nextDouble() * 2 - 1) * jitter;
            double jy = style == Style.BOT || e == durationMs ? 0 : (random.nextDouble() * 2 - 1) * jitter;
            t = start + e;
            move(x0 + s * dx + side * nx + jx, y0 + s * dy + side * ny + jy);
        }
        t = start + durationMs;
        return this;
    }

    // ---- Hazır senaryolar (frontend testleriyle aynı düzen: MouseLayout) ----

    /** MOUSE_DEVICE değeri; recorder.js deviceInfo biçimi. */
    public static String device(String choice) {
        return "choice=" + choice + ";screen=1440x900;dpr=2;window=1440x820;arena=800x500;arenaPx=800x500";
    }

    /**
     * Hedef tıklama: 15 hedef. HUMAN: hareket süresi = 200 + 150·ID ms (Fitts), varışta 80 ms duraksama, 100 ms
     * basılı tutma. BOT: sabit hızla (1 px/ms) dümdüz, varır varmaz tıklar.
     */
    public static MouseSim target(Style style, String choice, long seed) {
        MouseSim sim = new MouseSim(MouseLayout.ARENA_WIDTH, MouseLayout.ARENA_HEIGHT, 1_000_000, seed);
        sim.add(EventType.MOUSE_DEVICE, device(choice));
        sim.add(EventType.POINTER_TYPE, "mouse");
        sim.add(EventType.TARGET_SHOWN, 0);
        Point at = new Point(120, 120);
        for (int k = 0; k < MouseLayout.TARGETS.size(); k++) {
            Target to = MouseLayout.TARGETS.get(k);
            double distance = Math.hypot(to.x() - at.x(), to.y() - at.y());
            long duration = style == Style.BOT ? Math.max(16, Math.round(distance))
                    : Math.round(200 + 150 * MouseLayout.fittsId(distance, to.d()));
            sim.stroke(style, at.x(), at.y(), to.x(), to.y(), duration, style == Style.BOT ? 16 : 8, 18, 0.6);
            sim.pause(style == Style.BOT ? 1 : 80);
            sim.pointer(EventType.POINTER_DOWN, to.x(), to.y());
            sim.add(EventType.TARGET_HIT, k);
            if (k + 1 < MouseLayout.TARGETS.size()) {
                sim.add(EventType.TARGET_SHOWN, k + 1);
            }
            sim.pause(style == Style.BOT ? 5 : 100);
            sim.pointer(EventType.POINTER_UP, to.x(), to.y());
            at = new Point(to.x(), to.y());
        }
        return sim;
    }

    /**
     * Slider: 5 deneme. HUMAN: hedefi 4 birim aşıp geri döner, bırakır; ilk denemede bıraktıktan sonra yeniden
     * tutup 1 birim düzeltir; "Tamam". BOT: tutamacı sabit hızla tam hedefe götürür.
     */
    public static MouseSim slider(Style style, String choice, long seed) {
        MouseSim sim = new MouseSim(MouseLayout.SLIDER_ARENA_WIDTH, MouseLayout.SLIDER_ARENA_HEIGHT, 2_000_000, seed);
        sim.add(EventType.MOUSE_DEVICE, device(choice).replace("arena=800x500", "arena=800x240"));
        double y = 140;
        for (int trial = 0; trial < MouseLayout.SLIDER_TARGETS.size(); trial++) {
            int target = MouseLayout.SLIDER_TARGETS.get(trial);
            sim.add(EventType.SLIDER_TARGET, trial + ":" + target);
            sim.pause(300);
            double x0 = MouseLayout.sliderX(MouseLayout.SLIDER_MIN);
            sim.pointer(EventType.POINTER_DOWN, x0, y);
            sim.add(EventType.SLIDER_GRAB, trial);
            int released;
            if (style == Style.BOT) {
                double x1 = MouseLayout.sliderX(target);
                sim.stroke(style, x0, y, x1, y, Math.round(x1 - x0), 16, 0, 0);
                released = target;
                sim.pointer(EventType.POINTER_UP, x1, y);
            } else {
                double over = MouseLayout.sliderX(target + 4);
                double back = MouseLayout.sliderX(target);
                sim.stroke(style, x0, y, over, y + 2, 500 + 3L * target, 8, 1.5, 0.4);
                sim.pause(60);
                sim.stroke(style, over, y + 2, back, y + 1, 220, 8, 0.5, 0.3);
                sim.pause(120);
                released = trial == 0 ? target + 1 : target;
                sim.pointer(EventType.POINTER_UP, MouseLayout.sliderX(released), y + 1);
            }
            sim.add(EventType.SLIDER_RELEASE, trial + ":" + released + ":" + target);
            if (style == Style.HUMAN && trial == 0) {
                // Bırakma sonrası düzeltme: yeniden tut, 1 birim geri
                sim.pause(400);
                double from = MouseLayout.sliderX(released);
                sim.pointer(EventType.POINTER_DOWN, from, y);
                sim.add(EventType.SLIDER_GRAB, trial);
                sim.stroke(style, from, y, MouseLayout.sliderX(target), y, 200, 8, 0.3, 0.2);
                sim.pause(80);
                sim.pointer(EventType.POINTER_UP, MouseLayout.sliderX(target), y);
                sim.add(EventType.SLIDER_RELEASE, trial + ":" + target + ":" + target);
                released = target;
            }
            sim.pause(style == Style.BOT ? 10 : 500);
            sim.pointer(EventType.POINTER_DOWN, 740, 200).add(EventType.SLIDER_CONFIRM, trial + ":" + released + ":" + target);
            sim.pause(90).pointer(EventType.POINTER_UP, 740, 200);
        }
        return sim;
    }

    /**
     * Çizgi takibi. HUMAN: yolun yanında ±offset px sinüs biçimli sapma; köşelerde yarı hız; bir kez yoldan
     * 14 px uzaklaşıp döner. BOT: yolun tam üstünde sabit hız (0,5 px/ms).
     */
    public static MouseSim trace(Style style, String choice, double offset, long seed) {
        MouseSim sim = new MouseSim(MouseLayout.ARENA_WIDTH, MouseLayout.ARENA_HEIGHT, 3_000_000, seed);
        sim.add(EventType.MOUSE_DEVICE, device(choice));
        List<Point> path = MouseLayout.TRACE_PATH;
        Point start = path.getFirst();
        sim.pointer(EventType.POINTER_DOWN, start.x(), start.y());
        sim.add(EventType.TRACE_START, 0);
        // Yol uzunluğu boyunca konum: her 8 ms'de hız × 8 px ilerlenir (yay uzunluğuna göre ara değer)
        double[] cumulative = new double[path.size()];
        for (int i = 1; i < path.size(); i++) {
            cumulative[i] = cumulative[i - 1] + path.get(i - 1).distanceTo(path.get(i));
        }
        double total = cumulative[path.size() - 1];
        double along = 0;
        int segment = 1;
        while (along < total) {
            while (segment < path.size() - 1 && cumulative[segment] < along) {
                segment++;
            }
            final int index = segment;
            boolean corner = MouseLayout.TRACE_CORNERS.stream().anyMatch(c -> Math.abs(c - index) <= 6);
            double v = style == Style.BOT ? 0.5 : (corner ? 0.25 : 0.55); // px/ms
            along = Math.min(total, along + v * 8);
            while (segment < path.size() - 1 && cumulative[segment] < along) {
                segment++;
            }
            Point a = path.get(segment - 1);
            Point b = path.get(segment);
            double length = cumulative[segment] - cumulative[segment - 1];
            double f = length == 0 ? 1 : (along - cumulative[segment - 1]) / length;
            double nx = length == 0 ? 0 : -(b.y() - a.y()) / length;
            double ny = length == 0 ? 0 : (b.x() - a.x()) / length;
            double off = 0;
            if (style == Style.HUMAN) {
                off = offset * Math.sin(along / 60.0);
                if (segment >= 100 && segment < 106) {
                    off = 14; // bir kez yoldan uzaklaşma
                }
            }
            sim.pause(8);
            sim.move(a.x() + f * (b.x() - a.x()) + off * nx, a.y() + f * (b.y() - a.y()) + off * ny);
        }
        Point end = path.getLast();
        sim.add(EventType.TRACE_END, path.size() - 2);
        sim.pause(60).pointer(EventType.POINTER_UP, end.x(), end.y());
        return sim;
    }

    /** /logs/sync gövdesi için olay dizisi (JSON). */
    public static String json(List<NewInteractionEvent> events) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < events.size(); i++) {
            NewInteractionEvent e = events.get(i);
            if (i > 0) {
                out.append(',');
            }
            out.append("{\"eventType\":\"").append(e.eventType()).append("\",\"timestamp\":").append(e.timestamp())
                    .append(",\"value\":").append(e.value() == null ? "null" : "\"" + e.value() + "\"")
                    .append(",\"sequenceNo\":").append(e.sequenceNo()).append('}');
        }
        return out.append(']').toString();
    }
}
