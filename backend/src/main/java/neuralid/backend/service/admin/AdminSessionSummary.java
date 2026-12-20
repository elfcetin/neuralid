package neuralid.backend.service.admin;

import neuralid.backend.db.BankMode;
import neuralid.backend.db.BankSessionStatus;
import neuralid.backend.db.TransferStatus;
import neuralid.backend.service.risk.RiskAction;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Oturum listesindeki bir satır.
 *
 * @param account     hesap sahibi (iddia edilen kimlik)
 * @param actor       klavyedeki gerçek kişi
 * @param finalRisk   son kararın birikimli riski; karar yoksa null
 * @param finalAction son kararın eşiklerden gelen aksiyonu; karar yoksa null
 * @param rulesFired  oturumda tetiklenen kurallar (tekrarsız, sıralı)
 * @param transferStatus yalnızca eski NeuralBank oturumlarında dolu
 * @param synthetic   hesap sahibi ya da klavyedeki kişi simüle katılımcı (participant.synthetic)
 * @param inputDevice fare testlerinde seçilen cihaz: mouse | trackpad | unknown; fare testi yoksa null
 * @param screenWidth ekran boyutu (CSS px) ve devicePixelRatio: ilk fare testinden; yoksa null
 * @param stroopSkipped katılımcı onay ekranında renk görme güçlüğü bildirdi, oturumda Stroop yok (V13)
 */
public record AdminSessionSummary(UUID bankSessionId, UUID account, UUID actor, boolean genuine, BankMode mode,
                                  BankSessionStatus status, TransferStatus transferStatus, boolean stepUpPassed,
                                  OffsetDateTime startedAt, OffsetDateTime endedAt, Integer finalRisk,
                                  RiskAction finalAction, List<String> rulesFired,
                                  boolean synthetic, String inputDevice, Integer screenWidth,
                                  Integer screenHeight, Double devicePixelRatio, boolean stroopSkipped) {
}
