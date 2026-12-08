package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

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
        List<NewInteractionEvent> events = context.categorized();

        List<Long> dwells = AbstractFeatureExtractor.dwellTimes(events);
        List<Long> flights = AbstractFeatureExtractor.flightTimes(events);

        List<Long> downs = events.stream()
                .filter(AbstractFeatureExtractor::isKeyDown)
                .map(NewInteractionEvent::timestamp)
                .toList();

        long totalTime = 0;
        if (!downs.isEmpty()) {
            long end = downs.getLast();
            for (NewInteractionEvent e : events) {
                if (e.eventType() == EventType.KEY_UP) {
                    end = Math.max(end, e.timestamp());
                }
            }
            totalTime = Math.max(0, end - downs.getFirst());
        }

        int pauses = 0;
        for (int i = 1; i < downs.size(); i++) {
            if (downs.get(i) - downs.get(i - 1) >= AbstractFeatureExtractor.PAUSE_THRESHOLD_MS) {
                pauses++;
            }
        }

        long corrections = events.stream().filter(AbstractFeatureExtractor::isDeletion).count();

        return FeatureVector.builder()
                .put(AbstractFeatureExtractor.DWELL_MEAN_MS, AbstractFeatureExtractor.mean(dwells))
                .put(AbstractFeatureExtractor.DWELL_STD_MS, AbstractFeatureExtractor.std(dwells))
                .put(AbstractFeatureExtractor.FLIGHT_MEAN_MS, AbstractFeatureExtractor.mean(flights))
                .put(AbstractFeatureExtractor.FLIGHT_STD_MS, AbstractFeatureExtractor.std(flights))
                .put(TOTAL_TYPING_TIME_MS, totalTime)
                .put(PAUSE_COUNT, pauses)
                .put(CORRECTION_COUNT, corrections)
                .build();
    }
}
