package neuralid.backend.service.admin;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.BankField;
import neuralid.backend.service.extraction.ParagraphFeatureExtractor;
import neuralid.backend.service.extraction.TurkishQKeyboard.DigraphClass;

import java.util.ArrayList;
import java.util.List;

/**
 * Oturum detayında segmentin özet satırı (ör. paragrafta yakın/orta/uzak tuş geçişi). Değer segmentin
 * davranış vektöründen; unit "ms" ya da "%" ("100 karakterde"), oranlarda boş.
 */
public record AdminMetric(String label, double value, String unit) {

    private static final String P = BankField.PARAGRAPH.prefix();

    private record Spec(String feature, String label, String unit) {
    }

    private static final List<Spec> PARAGRAPH = List.of(
            new Spec(P + ParagraphFeatureExtractor.digraphMean(DigraphClass.NEAR), "Yakın tuş geçişi (ort.)", "ms"),
            new Spec(P + ParagraphFeatureExtractor.digraphMean(DigraphClass.MID), "Orta uzaklık geçişi (ort.)", "ms"),
            new Spec(P + ParagraphFeatureExtractor.digraphMean(DigraphClass.FAR), "Uzak tuş geçişi (ort.)", "ms"),
            new Spec(P + ParagraphFeatureExtractor.FAR_NEAR_RATIO, "Uzak / yakın oranı", ""),
            new Spec(P + ParagraphFeatureExtractor.ERRORS_PER_100, "Hata oranı", "%"));

    /** Segment tipine göre özet; vektör yoksa ya da tipin özeti yoksa boş. */
    static List<AdminMetric> summary(TaskType segment, String[] names, Double[] values) {
        if (segment != TaskType.PARAGRAPH || names == null || values == null) {
            return List.of();
        }
        List<AdminMetric> result = new ArrayList<>();
        for (Spec spec : PARAGRAPH) {
            for (int i = 0; i < names.length && i < values.length; i++) {
                if (names[i].equals(spec.feature()) && values[i] != null) {
                    result.add(new AdminMetric(spec.label(), values[i], spec.unit()));
                }
            }
        }
        return List.copyOf(result);
    }
}
