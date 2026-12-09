package neuralid.backend.db;

import java.time.OffsetDateTime;
import java.util.UUID;

// Bir katılımcının bir görevi kaç kez ve en son ne zaman gönderdiği (görev seçimi için)
public record TaskLastSeen(UUID taskId, OffsetDateTime lastSubmittedAt, Long seenCount) {
}
