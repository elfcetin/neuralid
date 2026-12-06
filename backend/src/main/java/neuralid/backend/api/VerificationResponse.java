package neuralid.backend.api;

import neuralid.backend.db.VerificationStatus;

// GET /api/v1/sessions/{id}/verification cevabı. ENROLLING'de score ve threshold null.
public record VerificationResponse(VerificationStatus status,
                                   int enrolledCount,
                                   int requiredSessions,
                                   Double score,
                                   Double threshold) {
}
