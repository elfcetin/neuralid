package neuralid.backend.api.bank;

import neuralid.backend.db.TransferStatus;

// transferStatus: transfer henüz gönderilmediyse null
public record VerifyStepUpResponse(boolean verified, TransferStatus transferStatus) {
}
