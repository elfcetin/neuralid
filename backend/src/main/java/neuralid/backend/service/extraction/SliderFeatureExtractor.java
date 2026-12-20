package neuralid.backend.service.extraction;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.AbstractFeatureExtractor.MousePoint;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Slider testi (MOUSE_SLIDER; frontend SliderTest). 3 deneme ({@link MouseLayout#SLIDER_TARGETS}); her
 * denemede tutamaç 0'dan başlar, katılımcı onu hedef değere sürükleyip bırakır. Bıraktıktan sonra yeniden
 * tutup düzeltebilir; denemeyi "Tamam" bitirir.
 *
 * <p>Olaylar: SLIDER_TARGET "deneme:hedef" (denemenin başı), POINTER_DOWN + SLIDER_GRAB "deneme" (tutma),
 * POINTER_MOVE (sürükleme), POINTER_UP + SLIDER_RELEASE "deneme:değer:hedef", SLIDER_CONFIRM. Bir denemenin
 * olayları kendi SLIDER_TARGET'ından bir sonrakine kadardır. Gösterilen değer istemcideki gibi hesaplanır:
 * tutamaç merkezi = imleç x'i − tutulduğu andaki (imleç − tutamaç) farkı ({@link MouseLayout#sliderValue}).
 *
 * <ul>
 *   <li>{@link #OVERSHOOT_COUNT}: değerin hedefi başlangıç tarafından öbür tarafa geçmesi (her geçiş bir).</li>
 *   <li>{@link #REVERSAL_COUNT}: geri düzeltme; değerin yön değiştirmesi (en az {@link #REVERSAL_UNITS} birim).</li>
 *   <li>Sürükleme hız profili (imleç, px/ms, {@link MouseTrack#RESAMPLE_MS} örnekli), sürükleme başına:
 *       {@link #DRAG_PEAK_SPEED_MEAN} en yüksek hız, {@link #DRAG_SPEED_MEAN} yol / süre,
 *       {@link #TIME_TO_PEAK_RATIO_MEAN} en yüksek hıza varış / sürükleme süresi (0 = başta, 1 = sonda).</li>
 *   <li>{@link #TIME_TO_FINAL_MEAN_MS}: denemenin başından son bırakışa (son ayar) kadar.</li>
 *   <li>{@link #POST_RELEASE_CORRECTION_COUNT}: bırakma sonrası düzeltme; ilk bırakıştan sonra yeniden tutma.</li>
 *   <li>{@link #FINAL_ERROR_MEAN}: son bırakılan değerin hedefe uzaklığı (birim).</li>
 * </ul>
 */
@Component
public class SliderFeatureExtractor implements FeatureExtractor {

    public static final String PREFIX = "sld_";
    public static final String OVERSHOOT_COUNT = PREFIX + "overshootCount";
    public static final String REVERSAL_COUNT = PREFIX + "reversalCount";
    public static final String DRAG_PEAK_SPEED_MEAN = PREFIX + "dragPeakSpeedMean";
    public static final String DRAG_SPEED_MEAN = PREFIX + "dragSpeedMean";
    public static final String TIME_TO_PEAK_RATIO_MEAN = PREFIX + "timeToPeakRatioMean";
    public static final String TIME_TO_FINAL_MEAN_MS = PREFIX + "timeToFinalMeanMs";
    public static final String POST_RELEASE_CORRECTION_COUNT = PREFIX + "postReleaseCorrectionCount";
    public static final String FINAL_ERROR_MEAN = PREFIX + "finalErrorMean";

    // Bundan küçük geri gidiş titreme sayılır, düzeltme değil
    static final int REVERSAL_UNITS = 2;

    /** Bir sürükleme: tutma → bırakma arası imleç noktaları ve her noktada gösterilen değer. */
    record Drag(List<MousePoint> points, List<Integer> values) {
    }

    /** Bir deneme: hedef, başlangıç zamanı, sürüklemeler ve son bırakılan değer (yoksa null). */
    record Trial(int target, long shownAt, List<Drag> drags, Integer finalValue, Long finalReleaseAt) {
    }

    @Override
    public TaskType supportedTaskType() {
        return TaskType.MOUSE_SLIDER;
    }

    @Override
    public FeatureVector extract(ExtractionContext context) {
        List<Trial> trials = trials(context.events());

        int overshoots = 0;
        int reversals = 0;
        int regrabs = 0;
        List<Double> peaks = new ArrayList<>();
        List<Double> speeds = new ArrayList<>();
        List<Double> peakRatios = new ArrayList<>();
        List<Double> toFinal = new ArrayList<>();
        List<Double> errors = new ArrayList<>();
        for (Trial trial : trials) {
            List<Integer> values = new ArrayList<>();
            values.add(MouseLayout.SLIDER_MIN);
            for (Drag drag : trial.drags()) {
                values.addAll(drag.values());
                DragProfile profile = profile(drag.points());
                if (profile != null) {
                    peaks.add(profile.peak());
                    speeds.add(profile.mean());
                    peakRatios.add(profile.timeToPeakRatio());
                }
            }
            overshoots += overshoots(values, trial.target());
            reversals += reversals(values);
            regrabs += Math.max(0, trial.drags().size() - 1);
            if (trial.finalReleaseAt() != null) {
                toFinal.add((double) Math.max(0, trial.finalReleaseAt() - trial.shownAt()));
            }
            if (trial.finalValue() != null) {
                errors.add((double) Math.abs(trial.finalValue() - trial.target()));
            }
        }

        return FeatureVector.builder()
                .put(OVERSHOOT_COUNT, overshoots)
                .put(REVERSAL_COUNT, reversals)
                .put(DRAG_PEAK_SPEED_MEAN, AbstractFeatureExtractor.mean(peaks))
                .put(DRAG_SPEED_MEAN, AbstractFeatureExtractor.mean(speeds))
                .put(TIME_TO_PEAK_RATIO_MEAN, AbstractFeatureExtractor.mean(peakRatios))
                .put(TIME_TO_FINAL_MEAN_MS, AbstractFeatureExtractor.mean(toFinal))
                .put(POST_RELEASE_CORRECTION_COUNT, regrabs)
                .put(FINAL_ERROR_MEAN, AbstractFeatureExtractor.mean(errors))
                .build();
    }

    record DragProfile(double peak, double mean, double timeToPeakRatio) {
    }

    // Sürüklemenin hız profili; süresi 0 ya da tek noktaysa null
    static DragProfile profile(List<MousePoint> points) {
        if (points.size() < 2) {
            return null;
        }
        long duration = points.getLast().timestamp() - points.getFirst().timestamp();
        if (duration <= 0) {
            return null;
        }
        List<MousePoint> resampled = MouseTrack.resample(points);
        double[] speeds = MouseTrack.speeds(resampled);
        int peakAt = 0;
        for (int i = 1; i < speeds.length; i++) {
            if (speeds[i] > speeds[peakAt]) {
                peakAt = i;
            }
        }
        double ratio = speeds.length == 0 ? 0
                : Math.min(1, (resampled.get(peakAt).timestamp() + MouseTrack.RESAMPLE_MS / 2.0
                - points.getFirst().timestamp()) / duration);
        return new DragProfile(MouseTrack.max(speeds), MouseTrack.pathLength(points) / duration, ratio);
    }

    // Başlangıç tarafından hedefin öbür tarafına her geçiş (hedefin üstünde durmak geçiş değil)
    static int overshoots(List<Integer> values, int target) {
        if (values.isEmpty()) {
            return 0;
        }
        int startSide = Integer.signum(values.getFirst() - target);
        if (startSide == 0) {
            startSide = -1;
        }
        int count = 0;
        boolean beyond = false;
        for (int v : values) {
            boolean nowBeyond = Integer.signum(v - target) == -startSide;
            if (nowBeyond && !beyond) {
                count++;
            }
            if (Integer.signum(v - target) == startSide) {
                beyond = false;
            } else if (nowBeyond) {
                beyond = true;
            }
        }
        return count;
    }

    // Yön değişimi: o yöndeki en uç değerden en az REVERSAL_UNITS geri
    static int reversals(List<Integer> values) {
        if (values.size() < 2) {
            return 0;
        }
        int count = 0;
        int direction = 0;
        int extreme = values.getFirst();
        for (int v : values) {
            if (direction >= 0 && v > extreme || direction <= 0 && v < extreme) {
                if (direction == 0) {
                    direction = Integer.signum(v - extreme);
                }
                extreme = v;
            } else if (direction != 0 && Math.abs(v - extreme) >= REVERSAL_UNITS) {
                count++;
                direction = -direction;
                extreme = v;
            }
        }
        return count;
    }

    /** Denemeler, sırayla. BOT_MOUSE kuralı da sürüklemeleri kullanır. */
    static List<Trial> trials(List<NewInteractionEvent> events) {
        double w = MouseLayout.SLIDER_ARENA_WIDTH;
        double h = MouseLayout.SLIDER_ARENA_HEIGHT;
        List<Trial> result = new ArrayList<>();
        Integer target = null;
        long shownAt = 0;
        List<Drag> drags = new ArrayList<>();
        Integer finalValue = null;
        Long finalReleaseAt = null;
        int currentValue = MouseLayout.SLIDER_MIN;

        MousePoint lastDown = null;
        Double offset = null;  // sürüklenirken: imleç x − tutamaç merkezi
        List<MousePoint> points = null;
        List<Integer> values = null;

        for (NewInteractionEvent e : events) {
            switch (e.eventType()) {
                case SLIDER_TARGET -> {
                    if (target != null) {
                        result.add(new Trial(target, shownAt, List.copyOf(drags), finalValue, finalReleaseAt));
                    }
                    target = MouseTrack.intPart(e.value(), 1);
                    shownAt = e.timestamp();
                    drags = new ArrayList<>();
                    finalValue = null;
                    finalReleaseAt = null;
                    currentValue = MouseLayout.SLIDER_MIN;
                    offset = null;
                }
                case POINTER_DOWN -> lastDown = MouseTrack.point(e, w, h);
                case SLIDER_GRAB -> {
                    if (target != null && lastDown != null) {
                        offset = lastDown.x() - MouseLayout.sliderX(currentValue);
                        points = new ArrayList<>(List.of(lastDown));
                        values = new ArrayList<>();
                    }
                }
                case POINTER_MOVE -> {
                    MousePoint p = MouseTrack.point(e, w, h);
                    if (offset != null && p != null) {
                        points.add(p);
                        values.add(MouseLayout.sliderValue(p.x() - offset));
                    }
                }
                case POINTER_UP -> {
                    MousePoint p = MouseTrack.point(e, w, h);
                    if (offset != null && p != null) {
                        points.add(p);
                        currentValue = MouseLayout.sliderValue(p.x() - offset);
                        values.add(currentValue);
                        drags.add(new Drag(List.copyOf(points), List.copyOf(values)));
                        finalValue = currentValue;
                        finalReleaseAt = p.timestamp();
                    }
                    offset = null;
                }
                case SLIDER_RELEASE -> {
                    // İstemcinin hesapladığı değer esastır (ekranda görünen)
                    Integer released = MouseTrack.intPart(e.value(), 1);
                    if (released != null && finalValue != null) {
                        finalValue = released;
                        currentValue = released;
                    }
                }
                default -> {
                    // diğer olaylar denemeyi etkilemez
                }
            }
        }
        if (target != null) {
            result.add(new Trial(target, shownAt, List.copyOf(drags), finalValue, finalReleaseAt));
        }
        return result;
    }
}
