package neuralid.backend.api.bank;

import neuralid.backend.db.TransferStatus;

// risk: bkz. CompleteSegmentResponse
public record TransferResponse(TransferStatus transferStatus, RiskAction action, Object risk) {
}
