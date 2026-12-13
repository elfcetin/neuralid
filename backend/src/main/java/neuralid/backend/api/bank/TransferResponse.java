package neuralid.backend.api.bank;

import neuralid.backend.db.TransferStatus;
import neuralid.backend.service.bank.SegmentResult;
import neuralid.backend.service.risk.RiskAction;

// COLLECTION'da her zaman COMPLETED / ALLOW / null
public record TransferResponse(TransferStatus transferStatus, RiskAction action, RiskResponse risk) {

    static TransferResponse of(SegmentResult r) {
        return new TransferResponse(r.transferStatus(), r.decision().applied(),
                RiskResponse.of(r.decision().assessment()));
    }
}
