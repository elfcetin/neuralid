package neuralid.backend.service.extraction;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.AbstractFeatureExtractor.MousePoint;
import neuralid.backend.service.extraction.MouseLayout.Point;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * BOT_MOUSE kuralının ham ölçümü: fare testlerinde hareketlerin ne kadar "kusursuz" olduğu. Profil gerektirmez,
 * doğrudan olaylardan hesaplanır.
 *
 * <p>Hareket: hedef tıklamada iki hedef arası, slider'da bir sürükleme (en az {@link #MIN_PATH_PX} px yol),
 * çizgi takibinde izin {@link #TRACE_WINDOW_MS}'lik dilimleri. Her hareket için:
 * <ul>
 *   <li>yol hatası (px): hedef ve slider'da noktaların başlangıç–bitiş doğrusuna, çizgide çizilen yola
 *       uzaklıklarının karekök ortalaması ({@link MouseTrack#RESAMPLE_MS} örnekli);</li>
 *   <li>hız değişkenliği: örneklenmiş hızların değişim katsayısı; baştaki ve sondaki duruş (hız &lt;
 *       {@link MouseTrack#REST_SPEED}) hariç. İnsan hareketi hızlanıp yavaşlar (çan biçimli profil, CV ≈ 0,5+);
 *       sabit hızlı bir betik ≈ 0.</li>
 * </ul>
 *
 * @param movements      ölçülen hareket sayısı
 * @param pathErrorPx    hareketlerin yol hatası medyanı
 * @param speedCv        hareketlerin hız değişkenliği medyanı
 */
public record MouseSignals(int movements, double pathErrorPx, double speedCv) {

    static final double MIN_PATH_PX = 50;
    static final long TRACE_WINDOW_MS = 500;

    private record Measure(double pathError, double speedCv) {
    }

    /** Fare testi olmayan segmentte null. */
    public static MouseSignals of(TaskType segment, List<NewInteractionEvent> events) {
        if (segment == null) {
            return null;
        }
        List<Measure> measures = switch (segment) {
            case MOUSE_TARGET -> straightMoves(TargetFeatureExtractor.movements(events).stream()
                    .map(TargetFeatureExtractor.Movement::points).toList());
            case MOUSE_SLIDER -> straightMoves(SliderFeatureExtractor.trials(events).stream()
                    .flatMap(t -> t.drags().stream()).map(SliderFeatureExtractor.Drag::points).toList());
            case MOUSE_TRACE -> traceWindows(TraceFeatureExtractor.strokes(events));
            default -> null;
        };
        if (measures == null) {
            return null;
        }
        return new MouseSignals(measures.size(),
                MouseTrack.median(measures.stream().map(Measure::pathError).toList()),
                MouseTrack.median(measures.stream().map(Measure::speedCv).toList()));
    }

    private static List<Measure> straightMoves(List<List<MousePoint>> moves) {
        List<Measure> result = new ArrayList<>();
        for (List<MousePoint> points : moves) {
            if (MouseTrack.pathLength(points) < MIN_PATH_PX) {
                continue;
            }
            List<MousePoint> resampled = MouseTrack.resample(points);
            result.add(new Measure(MouseTrack.chordDeviationRms(resampled), movingCv(resampled)));
        }
        return result;
    }

    private static List<Measure> traceWindows(List<List<MousePoint>> strokes) {
        List<Measure> result = new ArrayList<>();
        for (List<MousePoint> stroke : strokes) {
            List<MousePoint> resampled = MouseTrack.resample(stroke);
            int perWindow = (int) (TRACE_WINDOW_MS / MouseTrack.RESAMPLE_MS);
            for (int from = 0; from + perWindow <= resampled.size(); from += perWindow) {
                List<MousePoint> window = resampled.subList(from, from + perWindow);
                if (MouseTrack.pathLength(window) < MIN_PATH_PX) {
                    continue;
                }
                double sum = 0;
                for (MousePoint p : window) {
                    double d = MouseLayout.distanceToPath(new Point(p.x(), p.y()));
                    sum += d * d;
                }
                result.add(new Measure(Math.sqrt(sum / window.size()), movingCv(window)));
            }
        }
        return result;
    }

    // Baştaki ve sondaki duruş hariç hızların değişim katsayısı
    private static double movingCv(List<MousePoint> resampled) {
        double[] speeds = MouseTrack.speeds(resampled);
        int from = 0;
        int to = speeds.length;
        while (from < to && speeds[from] < MouseTrack.REST_SPEED) {
            from++;
        }
        while (to > from && speeds[to - 1] < MouseTrack.REST_SPEED) {
            to--;
        }
        return MouseTrack.cv(Arrays.copyOfRange(speeds, from, to));
    }
}
