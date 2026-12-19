package neuralid.backend.api.bank;

import neuralid.backend.db.BankSessionStatus;

// POST /bank-sessions/{id}/finish cevabı; status her zaman COMPLETED (diğer durumlar hata döner)
public record FinishSessionResponse(BankSessionStatus status) {
}
