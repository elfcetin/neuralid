package neuralid.backend.service.admin;

import neuralid.backend.db.BankMode;
import neuralid.backend.service.risk.RiskAction;

import java.time.OffsetDateTime;

/**
 * Oturum listesi filtresi; null alan filtrelenmez.
 *
 * @param action son segmentin (eşiklerin verdiği) kararı
 * @param source REAL ya da SYNTHETIC; null hepsi
 * @param before yalnızca bundan önce başlamış oturumlar (sayfalama)
 */
public record AdminSessionFilter(BankMode mode, Boolean genuine, RiskAction action, AdminDataSource source,
                                 OffsetDateTime before, int limit) {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 200;
}
