package neuralid.backend.api.bank;

import java.util.UUID;

public record LoginResponse(UUID bankSessionId, SegmentResponse loginSegment) {
}
