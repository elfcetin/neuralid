package neuralid.backend.service.extraction;

import java.util.UUID;

// Submit transaction'ı içinde yayınlanır; FeatureExtractionListener commit sonrası dinler.
public record SessionSubmittedEvent(UUID sessionId) {
}
