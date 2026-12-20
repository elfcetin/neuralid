package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.AbstractFeatureExtractor.MousePoint;
import neuralid.backend.service.extraction.MouseLayout.Target;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Hedef tıklama testi (MOUSE_TARGET; frontend TargetTest). {@link MouseLayout#TARGETS}'taki 15 daire sırayla
 * belirir; her biri bir öncekine basılınca. {@link MouseFeatureExtractor} (eski MOUSE görevi) temel alındı:
 * klavye kullanılmadığı için ortak (klavye) özellikleri yoktur, {@link FeatureExtractor}'ı doğrudan uygular.
 *
 * <p>Olaylar: POINTER_MOVE / POINTER_DOWN / POINTER_UP "x,y" (alana göre 0–1; burada alan pikseline
 * çevrilir), TARGET_SHOWN / TARGET_HIT / TARGET_MISS = hedef sırası. Bir hedefe basış, TARGET_HIT'ten hemen
 * önceki POINTER_DOWN'dur (aynı olay işleyicisi önce basışı yazar).
 *
 * <p>Hareket k (k = 1…14): hedef k−1'e basıştan hedef k'ye basışa. İlk hedef (orta) başlangıç noktasıdır;
 * ona giden hareket katılımcının imlecinin rastgele yerinden başladığı için sayılmaz.
 * <ul>
 *   <li>{@link #MOVE_TIME_MEAN_MS}: hareket süresi ortalaması (hedef belirdiği andan basışa; tepki dahil).</li>
 *   <li>{@link #FITTS_SLOPE_MS} / {@link #FITTS_INTERCEPT_MS}: hareket süresinin zorluk indeksine
 *       (ID = log2(D/W + 1), D: iki hedef merkezi arası, W: hedefin çapı) en küçük kareler doğrusu:
 *       MT = a + b·ID. Eğim ms/bit (ms tabanı uygulanır).</li>
 *   <li>{@link #PATH_EFFICIENCY_MEAN}: iki basış noktası arası düz uzaklık / izlenen yol (1 = dümdüz).</li>
 *   <li>{@link #PEAK_SPEED_MEAN}: hareketin en yüksek hızı (px/ms, {@link MouseTrack#RESAMPLE_MS} örnekli).</li>
 *   <li>{@link #OVERSHOOT_COUNT}: basmadan önce hedef dairesine girip yeniden çıkma, tüm hareketler toplamı.</li>
 *   <li>{@link #SUBMOVEMENTS_MEAN}: hız profilindeki alt hareket sayısı ({@link MouseTrack#submovements}).</li>
 *   <li>{@link #PRE_CLICK_PAUSE_MEDIAN_MS}: imlecin durduğu (hız &lt; {@link MouseTrack#REST_SPEED}) son andan
 *       basışa kadar.</li>
 *   <li>{@link #CLICK_HOLD_MEDIAN_MS}: hedefe basış → bırakış.</li>
 *   <li>{@link #MISS_COUNT}: hedefin dışına basış.</li>
 * </ul>
 * Sayımlar sayım tabanını (1), "Ms" ile bitenler ms tabanını (20 ms) kullanır ({@link FeatureVector}).
 */
@Component
public class TargetFeatureExtractor implements FeatureExtractor {

    public static final String PREFIX = "tgt_";
    public static final String MOVE_TIME_MEAN_MS = PREFIX + "moveTimeMeanMs";
    public static final String FITTS_SLOPE_MS = PREFIX + "fittsSlopeMs";
    public static final String FITTS_INTERCEPT_MS = PREFIX + "fittsInterceptMs";
    public static final String PATH_EFFICIENCY_MEAN = PREFIX + "pathEfficiencyMean";
    public static final String PEAK_SPEED_MEAN = PREFIX + "peakSpeedMean";
    public static final String OVERSHOOT_COUNT = PREFIX + "overshootCount";
    public static final String SUBMOVEMENTS_MEAN = PREFIX + "submovementsMean";
    public static final String PRE_CLICK_PAUSE_MEDIAN_MS = PREFIX + "preClickPauseMedianMs";
    public static final String CLICK_HOLD_MEDIAN_MS = PREFIX + "clickHoldMedianMs";
    public static final String MISS_COUNT = PREFIX + "missCount";

    /**
     * Bir hareket: hedef k'ye, önceki basıştan bu basışa kadarki noktalar (ilk ve son nokta basışlar).
     * holdMs: basılı tutma; bırakış yoksa null.
     */
    record Movement(int target, List<MousePoint> points, int overshoots, Long holdMs) {
        MousePoint start() {
            return points.getFirst();
        }

        MousePoint end() {
            return points.getLast();
        }

        long durationMs() {
            return end().timestamp() - start().timestamp();
        }
    }

    @Override
    public TaskType supportedTaskType() {
        return TaskType.MOUSE_TARGET;
    }

    @Override
    public FeatureVector extract(ExtractionContext context) {
        List<NewInteractionEvent> events = context.events();
        List<Movement> movements = movements(events);
        int misses = (int) events.stream().filter(e -> e.eventType() == EventType.TARGET_MISS).count();

        List<Double> times = new ArrayList<>();
        List<Double> ids = new ArrayList<>();
        List<Double> efficiency = new ArrayList<>();
        List<Double> peaks = new ArrayList<>();
        List<Double> submovements = new ArrayList<>();
        List<Double> pauses = new ArrayList<>();
        List<Long> holds = new ArrayList<>();
        int overshoots = 0;
        for (Movement m : movements) {
            Target from = MouseLayout.TARGETS.get(m.target() - 1);
            Target to = MouseLayout.TARGETS.get(m.target());
            times.add((double) m.durationMs());
            ids.add(MouseLayout.fittsId(Math.hypot(to.x() - from.x(), to.y() - from.y()), to.d()));
            double path = MouseTrack.pathLength(m.points());
            if (path > 0) {
                efficiency.add(Math.min(1, m.start().distanceTo(m.end()) / path));
            }
            double[] speeds = MouseTrack.speeds(MouseTrack.resample(m.points()));
            double[] smoothed = MouseTrack.smooth(speeds);
            peaks.add(MouseTrack.max(speeds));
            submovements.add((double) MouseTrack.submovements(smoothed));
            pauses.add((double) preClickPause(m));
            overshoots += m.overshoots();
            if (m.holdMs() != null) {
                holds.add(m.holdMs());
            }
        }
        double[] fit = fitLine(ids, times);

        return FeatureVector.builder()
                .put(MOVE_TIME_MEAN_MS, AbstractFeatureExtractor.mean(times))
                .put(FITTS_SLOPE_MS, fit[1])
                .put(FITTS_INTERCEPT_MS, fit[0])
                .put(PATH_EFFICIENCY_MEAN, AbstractFeatureExtractor.mean(efficiency))
                .put(PEAK_SPEED_MEAN, AbstractFeatureExtractor.mean(peaks))
                .put(OVERSHOOT_COUNT, overshoots)
                .put(SUBMOVEMENTS_MEAN, AbstractFeatureExtractor.mean(submovements))
                .put(PRE_CLICK_PAUSE_MEDIAN_MS, MouseTrack.median(pauses))
                .put(CLICK_HOLD_MEDIAN_MS, MouseTrack.median(holds))
                .put(MISS_COUNT, misses)
                .build();
    }

    /** Hedeflere hareketler, hedef sırasıyla (k ≥ 1). BOT_MOUSE kuralı da kullanır. */
    static List<Movement> movements(List<NewInteractionEvent> events) {
        double w = MouseLayout.ARENA_WIDTH;
        double h = MouseLayout.ARENA_HEIGHT;
        List<Movement> result = new ArrayList<>();
        MousePoint lastDown = null;   // son basış (henüz hedefe sayılmamış olabilir)
        MousePoint hitDown = null;    // önceki hedefe basış: hareketin başı
        List<MousePoint> points = null;
        boolean inside = false;
        int overshoots = 0;
        Movement awaitingUp = null;   // bırakışı beklenen son hareket
        long awaitingDownAt = 0;
        int awaitingIndex = -1;

        for (NewInteractionEvent e : events) {
            switch (e.eventType()) {
                case POINTER_MOVE -> {
                    MousePoint p = MouseTrack.point(e, w, h);
                    if (p != null && points != null) {
                        points.add(p);
                        int next = result.size() + 1;
                        if (next < MouseLayout.TARGETS.size()) {
                            Target t = MouseLayout.TARGETS.get(next);
                            boolean nowInside = Math.hypot(p.x() - t.x(), p.y() - t.y()) <= t.radius();
                            if (inside && !nowInside) {
                                overshoots++;
                            }
                            inside = nowInside;
                        }
                    }
                }
                case POINTER_DOWN -> lastDown = MouseTrack.point(e, w, h);
                case POINTER_UP -> {
                    if (awaitingUp != null) {
                        long hold = e.timestamp() - awaitingDownAt;
                        result.set(awaitingIndex, new Movement(awaitingUp.target(), awaitingUp.points(),
                                awaitingUp.overshoots(), hold >= 0 ? hold : null));
                        awaitingUp = null;
                    }
                }
                case TARGET_HIT -> {
                    Integer index = MouseTrack.intPart(e.value(), 0);
                    if (index == null || lastDown == null) {
                        break;
                    }
                    if (index == 0) {
                        hitDown = lastDown;
                    } else if (hitDown != null && index == result.size() + 1 && index < MouseLayout.TARGETS.size()) {
                        List<MousePoint> path = new ArrayList<>();
                        path.add(hitDown);
                        path.addAll(points);
                        path.add(lastDown);
                        Movement m = new Movement(index, List.copyOf(path), overshoots, null);
                        result.add(m);
                        awaitingUp = m;
                        awaitingIndex = result.size() - 1;
                        awaitingDownAt = lastDown.timestamp();
                        hitDown = lastDown;
                    } else {
                        break;
                    }
                    points = new ArrayList<>();
                    inside = false;
                    overshoots = 0;
                }
                default -> {
                    // diğer olaylar hareketi etkilemez
                }
            }
        }
        return result;
    }

    // İmlecin son kez hareket ettiği (hız ≥ REST_SPEED) andan basışa kadar; hiç hareket yoksa hareket süresi
    private static long preClickPause(Movement m) {
        List<MousePoint> points = m.points();
        long down = m.end().timestamp();
        for (int i = points.size() - 1; i > 0; i--) {
            MousePoint a = points.get(i - 1);
            MousePoint b = points.get(i);
            long dt = b.timestamp() - a.timestamp();
            double speed = a.distanceTo(b) / Math.max(1, dt);
            if (speed >= MouseTrack.REST_SPEED) {
                return Math.max(0, down - b.timestamp());
            }
        }
        return m.durationMs();
    }

    /** En küçük kareler doğrusu y = a + b·x; [a, b]. İki farklı x yoksa b = 0, a = ortalama. */
    static double[] fitLine(List<Double> x, List<Double> y) {
        int n = Math.min(x.size(), y.size());
        if (n == 0) {
            return new double[]{0, 0};
        }
        double mx = AbstractFeatureExtractor.mean(x.subList(0, n));
        double my = AbstractFeatureExtractor.mean(y.subList(0, n));
        double sxx = 0;
        double sxy = 0;
        for (int i = 0; i < n; i++) {
            sxx += (x.get(i) - mx) * (x.get(i) - mx);
            sxy += (x.get(i) - mx) * (y.get(i) - my);
        }
        if (sxx < 1e-9) {
            return new double[]{my, 0};
        }
        double b = sxy / sxx;
        return new double[]{my - b * mx, b};
    }
}
