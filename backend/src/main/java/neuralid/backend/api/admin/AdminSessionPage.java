package neuralid.backend.api.admin;

import neuralid.backend.service.admin.AdminSessionSummary;

import java.time.OffsetDateTime;
import java.util.List;

// nextBefore: sonraki sayfa için ?before= değeri; son sayfada null
public record AdminSessionPage(List<AdminSessionSummary> items, OffsetDateTime nextBefore) {

    static AdminSessionPage of(List<AdminSessionSummary> items, int limit) {
        return new AdminSessionPage(items, items.size() < limit ? null : items.getLast().startedAt());
    }
}
