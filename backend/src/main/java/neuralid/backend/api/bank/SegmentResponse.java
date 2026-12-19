package neuralid.backend.api.bank;

import neuralid.backend.db.TaskSession;
import neuralid.backend.db.TaskType;

import java.time.Instant;
import java.util.UUID;

// Açılan segment. sessionId, /logs/sync'teki sessionID'dir.
public record SegmentResponse(UUID sessionId, TaskType segment, Instant startedAt) {

    static SegmentResponse of(TaskSession session) {
        return new SegmentResponse(session.getSessionId(), session.getTask().getTaskType(),
                session.getStartedAt().toInstant());
    }
}
