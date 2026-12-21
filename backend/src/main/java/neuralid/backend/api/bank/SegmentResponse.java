package neuralid.backend.api.bank;

import neuralid.backend.db.TaskSession;
import neuralid.backend.db.TaskType;

import java.time.Instant;
import java.util.UUID;

/**
 * Açılan segment. sessionId, /logs/sync'teki sessionID'dir. content: testin içeriği (görev satırındaki
 * task.content; PARAGRAPH'ta yazılacak paragraf). İstemci testi bununla gösterir, böylece metnin tek kaynağı
 * sunucudadır.
 */
public record SegmentResponse(UUID sessionId, TaskType segment, Instant startedAt, String content) {

    static SegmentResponse of(TaskSession session) {
        return new SegmentResponse(session.getSessionId(), session.getTask().getTaskType(),
                session.getStartedAt().toInstant(), session.getTask().getContent());
    }
}
