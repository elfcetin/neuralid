package neuralid.backend.service.admin;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.BankField;
import neuralid.backend.service.extraction.DigitCodeFeatureExtractor;
import neuralid.backend.service.extraction.ParagraphFeatureExtractor;
import neuralid.backend.service.extraction.SliderFeatureExtractor;
import neuralid.backend.service.extraction.StroopFeatureExtractor;
import neuralid.backend.service.extraction.TargetFeatureExtractor;
import neuralid.backend.service.extraction.TraceFeatureExtractor;
import neuralid.backend.service.extraction.TurkishQKeyboard.DigraphClass;

import java.util.ArrayList;
import java.util.List;

/**
 * Oturum detayında segmentin özet satırı (ör. paragrafta yakın/orta/uzak tuş geçişi, fare testlerinde hareket
 * süresi ve sapma). Değer segmentin davranış vektöründen; unit "ms", "%" ("100 karakterde"), "px", "px/sn",
 * "ms/bit"; oranlarda ve sayımlarda boş. Hız vektörde px/ms'dir, özette px/sn gösterilir.
 */
public record AdminMetric(String label, double value, String unit) {

    private static final String P = BankField.PARAGRAPH.prefix();

    private record Spec(String feature, String label, String unit, double scale) {
        Spec(String feature, String label, String unit) {
            this(feature, label, unit, 1);
        }
    }

    private static final List<Spec> MOUSE_TARGET = List.of(
            new Spec(TargetFeatureExtractor.MOVE_TIME_MEAN_MS, "Hareket süresi (ort.)", "ms"),
            new Spec(TargetFeatureExtractor.FITTS_SLOPE_MS, "Fitts eğimi", "ms/bit"),
            new Spec(TargetFeatureExtractor.PATH_EFFICIENCY_MEAN, "Yol verimliliği", ""),
            new Spec(TargetFeatureExtractor.PEAK_SPEED_MEAN, "Tepe hız (ort.)", "px/sn", 1000),
            new Spec(TargetFeatureExtractor.OVERSHOOT_COUNT, "Hedefi aşma", ""),
            new Spec(TargetFeatureExtractor.PRE_CLICK_PAUSE_MEDIAN_MS, "Tıklama öncesi duraksama", "ms"));

    private static final List<Spec> MOUSE_SLIDER = List.of(
            new Spec(SliderFeatureExtractor.TIME_TO_FINAL_MEAN_MS, "Son ayara kadar süre (ort.)", "ms"),
            new Spec(SliderFeatureExtractor.OVERSHOOT_COUNT, "Hedefi aşma", ""),
            new Spec(SliderFeatureExtractor.REVERSAL_COUNT, "Geri düzeltme", ""),
            new Spec(SliderFeatureExtractor.POST_RELEASE_CORRECTION_COUNT, "Bırakma sonrası düzeltme", ""),
            new Spec(SliderFeatureExtractor.FINAL_ERROR_MEAN, "Son değerin hedefe uzaklığı (ort.)", ""));

    private static final List<Spec> MOUSE_TRACE = List.of(
            new Spec(TraceFeatureExtractor.DEVIATION_RMS, "Yoldan sapma (RMS)", "px"),
            new Spec(TraceFeatureExtractor.DEVIATION_MAX, "Yoldan sapma (en çok)", "px"),
            new Spec(TraceFeatureExtractor.SPEED_MEAN, "Hız (ort.)", "px/sn", 1000),
            new Spec(TraceFeatureExtractor.CORRECTION_COUNT, "Düzeltme", ""),
            new Spec(TraceFeatureExtractor.CORNER_SPEED_RATIO, "Köşe / düz hız oranı", ""));

    private static final List<Spec> PARAGRAPH = List.of(
            new Spec(P + ParagraphFeatureExtractor.digraphMean(DigraphClass.NEAR), "Yakın tuş geçişi (ort.)", "ms"),
            new Spec(P + ParagraphFeatureExtractor.digraphMean(DigraphClass.MID), "Orta uzaklık geçişi (ort.)", "ms"),
            new Spec(P + ParagraphFeatureExtractor.digraphMean(DigraphClass.FAR), "Uzak tuş geçişi (ort.)", "ms"),
            new Spec(P + ParagraphFeatureExtractor.FAR_NEAR_RATIO, "Uzak / yakın oranı", ""),
            new Spec(P + ParagraphFeatureExtractor.ERRORS_PER_100, "Hata oranı", "%"));

    private static final String C = DigitCodeFeatureExtractor.PREFIX;

    private static final List<Spec> DIGIT_CODE = List.of(
            new Spec(C + DigitCodeFeatureExtractor.CODE_TIME_MS, "Kod başına süre (ort.)", "ms"),
            new Spec(C + DigitCodeFeatureExtractor.DIGRAPH_NEAR_MS, "Komşu rakam geçişi (ort.)", "ms"),
            new Spec(C + DigitCodeFeatureExtractor.DIGRAPH_FAR_MS, "Uzak rakam geçişi (ort.)", "ms"),
            new Spec(C + DigitCodeFeatureExtractor.ENTER_LATENCY_MS, "Son rakamdan Enter'a", "ms"),
            new Spec(C + DigitCodeFeatureExtractor.WRONG_CODE_COUNT, "Yanlış kod", ""));

    private static final List<Spec> STROOP = List.of(
            new Spec(StroopFeatureExtractor.RT_CONGRUENT_MEAN_MS, "Tepki: uyumlu (ort.)", "ms"),
            new Spec(StroopFeatureExtractor.RT_INCONGRUENT_MEAN_MS, "Tepki: uyumsuz (ort.)", "ms"),
            new Spec(StroopFeatureExtractor.INTERFERENCE_MS, "Stroop etkisi", "ms"),
            new Spec(StroopFeatureExtractor.ERRORS_PER_100, "Hata oranı", "%"),
            new Spec(StroopFeatureExtractor.TIMEOUT_COUNT, "Süresi dolan", ""));

    /** Segment tipine göre özet; vektör yoksa ya da tipin özeti yoksa boş. */
    static List<AdminMetric> summary(TaskType segment, String[] names, Double[] values) {
        List<Spec> specs = switch (segment) {
            case PARAGRAPH -> PARAGRAPH;
            case MOUSE_TARGET -> MOUSE_TARGET;
            case MOUSE_SLIDER -> MOUSE_SLIDER;
            case MOUSE_TRACE -> MOUSE_TRACE;
            case DIGIT_CODE -> DIGIT_CODE;
            case STROOP -> STROOP;
            default -> List.of();
        };
        if (specs.isEmpty() || names == null || values == null) {
            return List.of();
        }
        List<AdminMetric> result = new ArrayList<>();
        for (Spec spec : specs) {
            for (int i = 0; i < names.length && i < values.length; i++) {
                if (names[i].equals(spec.feature()) && values[i] != null) {
                    result.add(new AdminMetric(spec.label(), values[i] * spec.scale(), spec.unit()));
                }
            }
        }
        return List.copyOf(result);
    }
}
