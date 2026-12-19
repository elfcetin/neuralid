package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Onay ekranında katılımcı kodunu yazma. Olaylar oturum açılmadan önce tarayıcıda tamponlanır ve
 * "Başla"da gönderilir; bu yüzden sunucunun oturum zamanları (startedAt/submittedAt) kullanılmaz,
 * tüm süreler istemci zaman damgalarından hesaplanır. KEYSTROKE/KEY_UP değeri tuş kategorisidir
 * (kodun kendisi kaydedilmez); ham tuş gelirse {@link KeyCategories} ile çevrilir.
 *
 * <p>Özellikler: dwell ve flight ortalama/sapma ({@link AbstractFeatureExtractor} ile aynı kurallar),
 * {@link #TOTAL_TYPING_TIME_MS} (ilk basış → son KEY_UP; KEY_UP yoksa son basış), {@link #PAUSE_COUNT}
 * (ardışık iki basış arası ≥ 2 sn), {@link #CORRECTION_COUNT} (DELETION sayısı).
 */
@Component
public class CodeEntryFeatureExtractor implements FeatureExtractor {

    public static final String TOTAL_TYPING_TIME_MS = "totalTypingTimeMs";
    public static final String PAUSE_COUNT = AbstractFeatureExtractor.PAUSE_COUNT;
    public static final String CORRECTION_COUNT = "correctionCount";

    @Override
    public TaskType supportedTaskType() {
        return TaskType.CODE_ENTRY;
    }

    @Override
    public FeatureVector extract(ExtractionContext context) {
        FeatureVector.Builder builder = FeatureVector.builder();
        putFeatures(List.of(context.categorized()), "", builder);
        return builder.build();
    }

    /**
     * Özellikleri {@code prefix} ile ekler. Her liste alana bir ziyarettir ({@link FieldEvents});
     * süreler ve duraksamalar ziyaret içinde ölçülür, ziyaretler arası boşluk sayılmaz.
     * Olaylar kategoriye çevrilmiş olmalı.
     */
    static void putFeatures(List<List<NewInteractionEvent>> visits, String prefix, FeatureVector.Builder builder) {
        List<Long> dwells = new ArrayList<>();
        List<Long> flights = new ArrayList<>();
        long totalTime = 0;
        int pauses = 0;
        long corrections = 0;

        for (List<NewInteractionEvent> events : visits) {
            dwells.addAll(AbstractFeatureExtractor.dwellTimes(events));
            flights.addAll(AbstractFeatureExtractor.flightTimes(events));

            List<Long> downs = events.stream()
                    .filter(AbstractFeatureExtractor::isKeyDown)
                    .map(NewInteractionEvent::timestamp)
                    .toList();
            totalTime += typingTime(events, downs);
            for (int i = 1; i < downs.size(); i++) {
                if (downs.get(i) - downs.get(i - 1) >= AbstractFeatureExtractor.PAUSE_THRESHOLD_MS) {
                    pauses++;
                }
            }
            corrections += events.stream().filter(AbstractFeatureExtractor::isDeletion).count();
        }

        builder.put(prefix + AbstractFeatureExtractor.DWELL_MEAN_MS, AbstractFeatureExtractor.mean(dwells))
                .put(prefix + AbstractFeatureExtractor.DWELL_STD_MS, AbstractFeatureExtractor.std(dwells))
                .put(prefix + AbstractFeatureExtractor.FLIGHT_MEAN_MS, AbstractFeatureExtractor.mean(flights))
                .put(prefix + AbstractFeatureExtractor.FLIGHT_STD_MS, AbstractFeatureExtractor.std(flights))
                .put(prefix + TOTAL_TYPING_TIME_MS, totalTime)
                .put(prefix + PAUSE_COUNT, pauses)
                .put(prefix + CORRECTION_COUNT, corrections);
    }

    // İlk basış → son KEY_UP (KEY_UP yoksa son basış); basış yoksa 0
    private static long typingTime(List<NewInteractionEvent> events, List<Long> downs) {
        if (downs.isEmpty()) {
            return 0;
        }
        long end = downs.getLast();
        for (NewInteractionEvent e : events) {
            if (e.eventType() == EventType.KEY_UP) {
                end = Math.max(end, e.timestamp());
            }
        }
        return Math.max(0, end - downs.getFirst());
    }
}
