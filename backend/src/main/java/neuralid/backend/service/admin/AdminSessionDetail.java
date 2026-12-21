package neuralid.backend.service.admin;

import java.util.List;

// Oturum ve segmentleri, açılış sırasıyla (LOGIN → testler)
public record AdminSessionDetail(AdminSessionSummary session, List<AdminSegment> segments) {
}
