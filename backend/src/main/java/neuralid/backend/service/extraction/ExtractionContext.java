package neuralid.backend.service.extraction;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;

import java.util.List;
import java.util.UUID;

/**
 * Bir oturumun özellik çıkarımı için gereken her şey.
 *
 * @param startedAtMs   sunucuda oturumun açıldığı an (epoch ms)
 * @param submittedAtMs sunucuda cevabın alındığı an (epoch ms)
 * @param events        oturumun olayları, sequenceNo sırasıyla. Zaman damgaları
 *                      istemci saatine göredir (epoch ms).
 */
public record ExtractionContext(
        UUID sessionId,
        TaskType taskType,
        long startedAtMs,
        long submittedAtMs,
        List<NewInteractionEvent> events
) {
    public ExtractionContext {
        events = List.copyOf(events);
    }
}
