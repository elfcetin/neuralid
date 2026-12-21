package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;

import java.util.List;
import java.util.UUID;

/**
 * Bir oturumun özellik çıkarımı için gereken her şey.
 *
 * @param startedAtMs   sunucuda oturumun açıldığı an (epoch ms)
 * @param submittedAtMs sunucuda cevabın alındığı an (epoch ms)
 * @param events        oturumun olayları, sequenceNo sırasıyla, olduğu gibi (KEYSTROKE/KEY_UP
 *                      değeri ham tuş ya da kategori olabilir). Zaman damgaları istemci saatine
 *                      göredir (epoch ms).
 * @param taskContent   görevin içeriği (TYPING: yazılacak metin, MOUSE: hedef JSON'u); yoksa ""
 */
public record ExtractionContext(
        UUID sessionId,
        TaskType taskType,
        long startedAtMs,
        long submittedAtMs,
        List<NewInteractionEvent> events,
        String taskContent
) {
    public ExtractionContext {
        events = List.copyOf(events);
        taskContent = taskContent == null ? "" : taskContent;
    }

    public ExtractionContext(UUID sessionId, TaskType taskType, long startedAtMs, long submittedAtMs,
                             List<NewInteractionEvent> events) {
        this(sessionId, taskType, startedAtMs, submittedAtMs, events, "");
    }

    /**
     * Olaylar, KEYSTROKE ve KEY_UP değerleri {@link KeyCategories} ile kategoriye çevrilmiş hâliyle.
     * Kategori temelli özellikler (ortak özellikler, CODE_ENTRY) bunu kullanır; böylece
     * ham tuş da eski kategori verisi de aynı sonucu verir.
     */
    public List<NewInteractionEvent> categorized() {
        return events.stream().map(ExtractionContext::categorize).toList();
    }

    static NewInteractionEvent categorize(NewInteractionEvent e) {
        if (e.eventType() != EventType.KEYSTROKE && e.eventType() != EventType.KEY_UP) {
            return e;
        }
        // Değeri olmayan basış kategorisizdir (eski davranış: hiçbir şeyle eşleşmez)
        if (e.value() == null) {
            return e;
        }
        return new NewInteractionEvent(e.eventType(), e.timestamp(), KeyCategories.categoryOf(e.value()), e.sequenceNo(),
                e.keyCode());
    }
}
