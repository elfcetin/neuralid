package neuralid.backend.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import neuralid.backend.db.EventType;

/**
 * @param code tuş olaylarında KeyboardEvent.code; isteğe bağlı, yalnızca hassas olmayan alanlarda gönderilir
 */
public record LogEventRequest(
        @NotNull EventType eventType,
        @NotNull Long timestamp,
        String value,
        @NotNull @Min(0) Integer sequenceNo,
        @Size(max = 32) String code
) {
}
