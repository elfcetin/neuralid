package neuralid.backend.api.bank;

import neuralid.backend.db.BankSessionStatus;
import neuralid.backend.service.bank.ProfileProgress;

/**
 * POST /bank-sessions/{id}/finish cevabı; status her zaman COMPLETED (diğer durumlar hata döner).
 *
 * @param profile hesabın profil ilerlemesi; klavyedeki kişi hesap sahibi değilse null
 */
public record FinishSessionResponse(BankSessionStatus status, ProfileProgress profile) {
}
