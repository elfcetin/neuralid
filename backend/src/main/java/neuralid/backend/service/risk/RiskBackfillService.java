package neuralid.backend.service.risk;

import neuralid.backend.db.TaskSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Toplanmış (COLLECTION) oturumların riskini güncel ayarlarla yeniden hesaplar. Özellik vektörlerine ve
 * profillere dokunmaz; ikinci çalıştırma hiçbir satırı değiştirmez. DEMO oturumlarının kararları
 * uygulanmış olduğundan olduğu gibi kalır. Yalnızca ağırlığı tanımlı (bataryada olan) segmentler yeniden
 * hesaplanır: eski NeuralBank DASHBOARD/TRANSFER segmentlerinin kararları olduğu gibi kalır.
 */
@Service
public class RiskBackfillService {

    private static final Logger log = LoggerFactory.getLogger(RiskBackfillService.class);

    public record Result(int segments, int changed, int failed) {
    }

    private final TaskSessionRepository taskSessionRepository;
    private final RiskService riskService;

    public RiskBackfillService(TaskSessionRepository taskSessionRepository, RiskService riskService) {
        this.taskSessionRepository = taskSessionRepository;
        this.riskService = riskService;
    }

    // Her segment kendi transaction'ında: biri başarısız olursa diğerleri yine yazılır
    public Result run() {
        List<UUID> segments = taskSessionRepository.findCollectedSegmentIds(
                riskService.config().risk().weights().keySet());
        int changed = 0;
        int failed = 0;
        for (UUID sessionId : segments) {
            try {
                if (riskService.reassess(sessionId)) {
                    changed++;
                }
            } catch (Exception e) {
                failed++;
                log.error("Could not rescore segment {}", sessionId, e);
            }
        }
        Result result = new Result(segments.size(), changed, failed);
        log.info("Risk backfill: {} segments, {} changed, {} failed", result.segments(), changed, failed);
        return result;
    }
}
