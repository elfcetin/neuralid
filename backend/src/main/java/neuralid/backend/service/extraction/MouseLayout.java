package neuralid.backend.service.extraction;

import java.util.ArrayList;
import java.util.List;

/**
 * Fare testlerinin sabit düzeni: frontend {@code bank/tests/mouse/mouse.js} ile birebir aynı (MouseLayoutTest
 * denetler). Düzen herkes için aynıdır; koordinatlar test alanının CSS pikseli (sol üst 0,0). Olaylarda konum
 * alana göre 0–1 gelir; {@link #toPx} alan boyutuyla çarpar.
 */
public final class MouseLayout {

    // Hedef tıklama ve çizgi takibi alanı
    public static final double ARENA_WIDTH = 800;
    public static final double ARENA_HEIGHT = 500;
    // Slider alanı
    public static final double SLIDER_ARENA_WIDTH = 800;
    public static final double SLIDER_ARENA_HEIGHT = 240;

    /** Hedef: merkez (x, y) ve çap d, piksel. */
    public record Target(double x, double y, double d) {
        public double radius() {
            return d / 2;
        }
    }

    // mouse.js TARGETS: ilki alanın ortasındaki başlangıç hedefi. Düzen 2 (V13) = düzen 1'in (15 hedef) ilk 10'u:
    // uzaklık 140–380 px, çap 24–72 px, Fitts ID ≈ 1,6–4,1 bit korunur. Düzen 1'le kaydedilmiş bir oturum yeniden
    // çıkarılırsa yalnızca ilk 10 hedefi (9 hareket) sayılır.
    public static final List<Target> TARGETS = List.of(
            new Target(400, 250, 48), new Target(536, 217, 24), new Target(344, 162, 30), new Target(105, 458, 52),
            new Target(459, 320, 72), new Target(200, 342, 52), new Target(534, 161, 24), new Target(673, 149, 72),
            new Target(539, 190, 52), new Target(736, 442, 44));

    // mouse.js SLIDER_TARGETS ve SLIDER. Düzen 2 (V13): düzen 1'in (79, 39, 60, 27, 75) ilk 3 değeri
    public static final List<Integer> SLIDER_TARGETS = List.of(79, 39, 60);
    public static final int SLIDER_MIN = 0;
    public static final int SLIDER_MAX = 100;
    public static final double SLIDER_TRACK_LEFT = 100;
    public static final double SLIDER_TRACK_RIGHT = 700;

    // mouse.js TRACE_CONTROL ve TRACE.samplesPerSegment
    public static final double[][] TRACE_CONTROL = {
            {70, 400}, {180, 130}, {320, 360}, {450, 120}, {590, 370}, {730, 110}};
    public static final int TRACE_SAMPLES_PER_SEGMENT = 40;
    // mouse.js TRACE.onPath / lookAhead: ilerleme yalnızca yola bu kadar yakınken ve en çok bu kadar örnek ileri
    public static final double TRACE_ON_PATH = 30;
    public static final int TRACE_LOOK_AHEAD = 12;

    /** Çizgi takibinin yolu: kontrol noktalarından geçen Catmull-Rom eğrisi (mouse.js tracePath). */
    public static final List<Point> TRACE_PATH = tracePath();

    /** Yol üstündeki köşeler: iç kontrol noktalarının yol örneği sırası. */
    public static final List<Integer> TRACE_CORNERS = traceCorners();

    public record Point(double x, double y) {
        public double distanceTo(Point o) {
            return Math.hypot(o.x - x, o.y - y);
        }
    }

    private MouseLayout() {
    }

    // Slider: tutamaç merkezinin x'i → gösterilen değer (tam sayı, uçlarda sınırlı); mouse.js sliderValue
    public static int sliderValue(double x) {
        double ratio = Math.min(1, Math.max(0, (x - SLIDER_TRACK_LEFT) / (SLIDER_TRACK_RIGHT - SLIDER_TRACK_LEFT)));
        return (int) Math.round(SLIDER_MIN + ratio * (SLIDER_MAX - SLIDER_MIN));
    }

    // Değer → tutamacın x'i; mouse.js sliderX
    public static double sliderX(double value) {
        return SLIDER_TRACK_LEFT + (value - SLIDER_MIN) / (SLIDER_MAX - SLIDER_MIN) * (SLIDER_TRACK_RIGHT - SLIDER_TRACK_LEFT);
    }

    // Fitts zorluk indeksi (Shannon), bit
    public static double fittsId(double distance, double width) {
        return Math.log(distance / width + 1) / Math.log(2);
    }

    // Noktanın yola (doğru parçalarına) en kısa uzaklığı; mouse.js distanceToPath
    public static double distanceToPath(Point p) {
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < TRACE_PATH.size() - 1; i++) {
            Point a = TRACE_PATH.get(i);
            Point b = TRACE_PATH.get(i + 1);
            double dx = b.x - a.x;
            double dy = b.y - a.y;
            double len2 = dx * dx + dy * dy;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((p.x - a.x) * dx + (p.y - a.y) * dy) / len2));
            best = Math.min(best, Math.hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy)));
        }
        return best;
    }

    /**
     * Çizgi takibinde ilerleme (mouse.js traceStep): yola yakınsa ({@link #TRACE_ON_PATH}) ve en çok
     * {@link #TRACE_LOOK_AHEAD} örnek ilerideyse en yakın örneğin sırası; değilse ilerleme değişmez.
     */
    public static int traceProgress(Point p, int progress) {
        if (distanceToPath(p) > TRACE_ON_PATH) {
            return progress;
        }
        int bestIndex = progress;
        double best = Double.POSITIVE_INFINITY;
        for (int i = Math.max(0, progress); i <= Math.min(TRACE_PATH.size() - 1, progress + TRACE_LOOK_AHEAD); i++) {
            double d = p.distanceTo(TRACE_PATH.get(i));
            if (d < best) {
                best = d;
                bestIndex = i;
            }
        }
        return best <= TRACE_ON_PATH ? Math.max(progress, bestIndex) : progress;
    }

    // Uniform Catmull-Rom; mouse.js ile aynı işlem sırası
    private static List<Point> tracePath() {
        int n = TRACE_CONTROL.length;
        List<Point> out = new ArrayList<>();
        for (int i = 0; i < n - 1; i++) {
            double[] p0 = TRACE_CONTROL[Math.max(0, i - 1)];
            double[] p1 = TRACE_CONTROL[i];
            double[] p2 = TRACE_CONTROL[i + 1];
            double[] p3 = TRACE_CONTROL[Math.min(n - 1, i + 2)];
            for (int s = 0; s < TRACE_SAMPLES_PER_SEGMENT; s++) {
                double t = (double) s / TRACE_SAMPLES_PER_SEGMENT;
                out.add(new Point(catmullRom(p0[0], p1[0], p2[0], p3[0], t), catmullRom(p0[1], p1[1], p2[1], p3[1], t)));
            }
        }
        out.add(new Point(TRACE_CONTROL[n - 1][0], TRACE_CONTROL[n - 1][1]));
        return List.copyOf(out);
    }

    private static double catmullRom(double a, double b, double c, double d, double t) {
        double t2 = t * t;
        double t3 = t2 * t;
        return 0.5 * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (-a + 3 * b - 3 * c + d) * t3);
    }

    private static List<Integer> traceCorners() {
        List<Integer> corners = new ArrayList<>();
        for (int i = 1; i < TRACE_CONTROL.length - 1; i++) {
            corners.add(i * TRACE_SAMPLES_PER_SEGMENT);
        }
        return List.copyOf(corners);
    }
}
