package neuralid.backend.service.extraction;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.AbstractFeatureExtractor.MousePoint;
import neuralid.backend.service.extraction.MouseLayout.Point;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Çizgi takibi testi (MOUSE_TRACE; frontend TraceTest). Katılımcı "Başla" dairesine basılı tutar ve
 * bırakmadan {@link MouseLayout#TRACE_PATH} yolunu "Bitiş"e kadar izler. Erken bırakırsa kaldığı yerden
 * yeniden basıp devam eder.
 *
 * <p>Olaylar: TRACE_START (iz başı; değer ilerleme), POINTER_MOVE "x,y", TRACE_RELEASE / TRACE_END (iz sonu).
 * Ölçümler yalnızca iz sürerken (TRACE_START ile TRACE_RELEASE/TRACE_END arası) gelen noktalardan.
 * <ul>
 *   <li>{@link #DEVIATION_RMS}, {@link #DEVIATION_MAX}: noktanın yola uzaklığı (px). RMS,
 *       {@link MouseTrack#RESAMPLE_MS} aralıklı yeniden örneklenmiş noktalardan (yavaş kısımlar fazla
 *       sayılmasın); en büyük ham noktalardan.</li>
 *   <li>{@link #SPEED_MEAN}: izlenen yol / iz süresi (px/ms); {@link #SPEED_CV}: örneklenmiş hızların
 *       değişim katsayısı.</li>
 *   <li>{@link #CORRECTION_COUNT}: yoldan {@link #CORRECTION_OUT_PX} px'ten fazla uzaklaşıp
 *       {@link #CORRECTION_BACK_PX} px'in içine dönme sayısı.</li>
 *   <li>{@link #CORNER_SPEED_RATIO}: köşelerdeki (iç kontrol noktalarının ±{@link #CORNER_ZONE} örneği)
 *       ortalama hız / köşe dışındaki ortalama hız. 1'den küçük = köşede yavaşlama. Konum, istemcideki gibi
 *       ilerleyen yol sırasıyla bulunur ({@link MouseLayout#traceProgress}).</li>
 *   <li>{@link #DURATION_MS}: iz süresi (bırakılan aralar hariç).</li>
 * </ul>
 */
@Component
public class TraceFeatureExtractor implements FeatureExtractor {

    public static final String PREFIX = "trc_";
    public static final String DEVIATION_RMS = PREFIX + "deviationRms";
    public static final String DEVIATION_MAX = PREFIX + "deviationMax";
    public static final String SPEED_MEAN = PREFIX + "speedMean";
    public static final String SPEED_CV = PREFIX + "speedCv";
    public static final String CORRECTION_COUNT = PREFIX + "correctionCount";
    public static final String CORNER_SPEED_RATIO = PREFIX + "cornerSpeedRatio";
    public static final String DURATION_MS = PREFIX + "durationMs";

    static final double CORRECTION_OUT_PX = 8;
    static final double CORRECTION_BACK_PX = 4;
    static final int CORNER_ZONE = 8;

    @Override
    public TaskType supportedTaskType() {
        return TaskType.MOUSE_TRACE;
    }

    @Override
    public FeatureVector extract(ExtractionContext context) {
        List<List<MousePoint>> strokes = strokes(context.events());

        double rmsSum = 0;
        int rmsCount = 0;
        double maxDeviation = 0;
        double path = 0;
        long duration = 0;
        List<Double> allSpeeds = new ArrayList<>();
        double cornerSum = 0;
        int cornerCount = 0;
        double straightSum = 0;
        int straightCount = 0;
        int corrections = 0;
        int progress = 0;

        for (List<MousePoint> stroke : strokes) {
            for (MousePoint p : stroke) {
                maxDeviation = Math.max(maxDeviation, MouseLayout.distanceToPath(new Point(p.x(), p.y())));
            }
            path += MouseTrack.pathLength(stroke);
            duration += stroke.getLast().timestamp() - stroke.getFirst().timestamp();

            List<MousePoint> resampled = MouseTrack.resample(stroke);
            double[] speeds = MouseTrack.speeds(resampled);
            boolean out = false;
            for (int i = 0; i < resampled.size(); i++) {
                Point p = new Point(resampled.get(i).x(), resampled.get(i).y());
                double d = MouseLayout.distanceToPath(p);
                rmsSum += d * d;
                rmsCount++;
                if (!out && d > CORRECTION_OUT_PX) {
                    out = true;
                } else if (out && d < CORRECTION_BACK_PX) {
                    out = false;
                    corrections++;
                }
                progress = MouseLayout.traceProgress(p, progress);
                if (i > 0) {
                    double speed = speeds[i - 1];
                    allSpeeds.add(speed);
                    if (nearCorner(progress)) {
                        cornerSum += speed;
                        cornerCount++;
                    } else {
                        straightSum += speed;
                        straightCount++;
                    }
                }
            }
        }

        double cornerRatio = cornerCount == 0 || straightCount == 0 || straightSum == 0 ? 1.0
                : (cornerSum / cornerCount) / (straightSum / straightCount);
        return FeatureVector.builder()
                .put(DEVIATION_RMS, rmsCount == 0 ? 0 : Math.sqrt(rmsSum / rmsCount))
                .put(DEVIATION_MAX, maxDeviation)
                .put(SPEED_MEAN, duration <= 0 ? 0 : path / duration)
                .put(SPEED_CV, MouseTrack.cv(allSpeeds.stream().mapToDouble(Double::doubleValue).toArray()))
                .put(CORRECTION_COUNT, corrections)
                .put(CORNER_SPEED_RATIO, cornerRatio)
                .put(DURATION_MS, duration)
                .build();
    }

    private static boolean nearCorner(int progress) {
        return MouseLayout.TRACE_CORNERS.stream().anyMatch(c -> Math.abs(progress - c) <= CORNER_ZONE);
    }

    /** İz parçaları: TRACE_START'tan TRACE_RELEASE/TRACE_END'e; basış noktası dahil, en az 2 noktalı. */
    static List<List<MousePoint>> strokes(List<NewInteractionEvent> events) {
        double w = MouseLayout.ARENA_WIDTH;
        double h = MouseLayout.ARENA_HEIGHT;
        List<List<MousePoint>> result = new ArrayList<>();
        MousePoint lastDown = null;
        List<MousePoint> current = null;
        for (NewInteractionEvent e : events) {
            switch (e.eventType()) {
                case POINTER_DOWN -> lastDown = MouseTrack.point(e, w, h);
                case TRACE_START -> {
                    current = new ArrayList<>();
                    if (lastDown != null) {
                        current.add(lastDown);
                    }
                }
                case POINTER_MOVE -> {
                    MousePoint p = MouseTrack.point(e, w, h);
                    if (current != null && p != null) {
                        current.add(p);
                    }
                }
                case TRACE_RELEASE, TRACE_END -> {
                    if (current != null && current.size() >= 2) {
                        result.add(List.copyOf(current));
                    }
                    current = null;
                }
                default -> {
                    // diğer olaylar izi etkilemez
                }
            }
        }
        return result;
    }
}
