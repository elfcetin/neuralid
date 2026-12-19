package neuralid.backend.api.bank;

import neuralid.backend.db.TaskType;

import java.util.List;
import java.util.UUID;

/**
 * @param tests          LOGIN'den sonra sırayla açılacak testler (neuralbank.battery.tests); boş olabilir
 * @param stepUpEnabled  SMS doğrulaması açık mı (neuralbank.step-up.enabled); DEMO'da STEP_UP/BLOCK sonrası
 *                       istemci yalnızca açıksa SMS ekranına gider
 */
public record LoginResponse(UUID bankSessionId, SegmentResponse loginSegment, List<TaskType> tests,
                            boolean stepUpEnabled) {
}
