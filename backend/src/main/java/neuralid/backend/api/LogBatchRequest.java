package neuralid.backend.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * Bir segmentin olayları. Tarayıcı 500'lük parçalar gönderir; sentetik üreteç bir segmentin tüm olaylarını
 * tek istekte gönderir (en büyük fare segmenti ~2000 olay), bu yüzden sınır {@link #MAX_EVENTS}.
 */
public record LogBatchRequest(
        @NotNull UUID sessionID,
        @NotEmpty @Size(max = LogBatchRequest.MAX_EVENTS) List<@Valid LogEventRequest> events
) {
    public static final int MAX_EVENTS = 5000;
}