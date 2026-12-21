package neuralid.backend.service.bank;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.risk.RiskProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bir oturumun segment sırası: LOGIN, ardından {@code neuralbank.battery.tests}. Yeni test eklemek: TaskType
 * değeri + FeatureExtractor + frontend bileşeni + {@code neuralbank.risk.weights.<TEST>} (+ task satırı için
 * bir migration).
 *
 * <p>Açılışta denetlenir: testler tekrarsız ve LOGIN değil; ağırlıklar bu segmentlerin her biri için tanımlı
 * ve pozitif, toplamları 1. Bataryada olmayan bir segmente ağırlık verilmişse 0 olmalı: varsayılan
 * ayarlardaki bir testi kapatan yapılandırma (ör. başka bataryalı bir entegrasyon testi) onun anahtarını
 * silemez, ama 0'layabilir.
 *
 * <p>Oturum bazında atlanabilen testler ({@link #SKIPPABLE}): katılımcı onay ekranında renk görme güçlüğü
 * bildirirse STROOP o oturumun sırasından çıkar ({@code bank_session.stroop_skipped}). Ağırlıklar
 * değişmez: risk motoru skorlanmış segmentlerin ağırlıklı ortalamasını aldığı için atlanan testin payı
 * kendiliğinden diğerlerine oranlı dağılır.
 */
@Component
public class BatteryPlan {

    static final double WEIGHT_SUM_TOLERANCE = 1e-6;

    // Oturumda atlanabilen testler
    public static final Set<TaskType> SKIPPABLE = Set.of(TaskType.STROOP);

    private final List<TaskType> segments;

    public BatteryPlan(BatteryProperties battery, RiskProperties risk) {
        List<TaskType> order = new ArrayList<>();
        order.add(TaskType.LOGIN);
        for (TaskType test : battery.tests()) {
            if (test == TaskType.LOGIN || order.contains(test)) {
                throw new IllegalArgumentException("neuralbank.battery.tests: LOGIN or duplicate test " + test);
            }
            order.add(test);
        }
        validateWeights(order, risk.weights());
        this.segments = List.copyOf(order);
    }

    static void validateWeights(List<TaskType> order, Map<TaskType, Double> weights) {
        if (!weights.keySet().containsAll(new HashSet<>(order))) {
            throw new IllegalArgumentException("neuralbank.risk.weights must be defined for " + order
                    + ", got " + weights.keySet());
        }
        for (Map.Entry<TaskType, Double> e : weights.entrySet()) {
            boolean inBattery = order.contains(e.getKey());
            if (inBattery && e.getValue() <= 0) {
                throw new IllegalArgumentException("neuralbank.risk.weights." + e.getKey() + " must be positive");
            }
            if (!inBattery && e.getValue() != 0) {
                throw new IllegalArgumentException("neuralbank.risk.weights." + e.getKey()
                        + " must be 0: not in the battery " + order);
            }
        }
        double sum = order.stream().mapToDouble(weights::get).sum();
        if (Math.abs(sum - 1.0) > WEIGHT_SUM_TOLERANCE) {
            throw new IllegalArgumentException("neuralbank.risk.weights must sum to 1, got " + sum);
        }
    }

    // LOGIN ve testler, açılış sırasıyla
    public List<TaskType> segments() {
        return segments;
    }

    // LOGIN'den sonraki testler
    public List<TaskType> tests() {
        return segments.subList(1, segments.size());
    }

    public boolean contains(TaskType segment) {
        return segments.contains(segment);
    }

    // Bu kadar segment açıldıktan sonra açılacak olan; sıra bittiyse null
    public TaskType next(int opened) {
        return opened < segments.size() ? segments.get(opened) : null;
    }

    /** Bir oturumun sırası: stroopSkipped ise STROOP çıkarılmış (bataryada yoksa fark etmez). */
    public List<TaskType> segments(boolean stroopSkipped) {
        if (!stroopSkipped) {
            return segments;
        }
        return segments.stream().filter(s -> !SKIPPABLE.contains(s)).toList();
    }

    // Oturumun LOGIN'den sonraki testleri
    public List<TaskType> tests(boolean stroopSkipped) {
        List<TaskType> order = segments(stroopSkipped);
        return order.subList(1, order.size());
    }

    // Oturumda bu kadar segment açıldıktan sonra açılacak olan; sıra bittiyse null
    public TaskType next(int opened, boolean stroopSkipped) {
        List<TaskType> order = segments(stroopSkipped);
        return opened < order.size() ? order.get(opened) : null;
    }
}
