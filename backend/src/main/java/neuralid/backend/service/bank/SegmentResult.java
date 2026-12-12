package neuralid.backend.service.bank;

import neuralid.backend.db.TaskType;

// Kapanan segmentin doğrulama özeti. enrolledCount UNSCORED'da 0.
public record SegmentResult(TaskType segment, ProfileStatus profileStatus, int enrolledCount, int requiredSessions) {
}
