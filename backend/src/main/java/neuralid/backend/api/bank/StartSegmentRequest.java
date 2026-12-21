package neuralid.backend.api.bank;

import jakarta.validation.constraints.NotNull;
import neuralid.backend.db.TaskType;

public record StartSegmentRequest(@NotNull TaskType segment) {
}
