package neuralid.backend.service.admin;

import java.util.List;

// Oturum ve segmentleri, sırayla (LOGIN → DASHBOARD → TRANSFER)
public record AdminSessionDetail(AdminSessionSummary session, List<AdminSegment> segments) {
}
