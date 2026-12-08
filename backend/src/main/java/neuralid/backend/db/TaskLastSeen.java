package neuralid.backend.db;

import java.time.OffsetDateTime;
import java.util.UUID;

// Bir katılımcının bir görevi en son gönderdiği an (görev seçimi için)
public record TaskLastSeen(UUID taskId, OffsetDateTime lastSubmittedAt) {
}
