package neuralid.backend.service.bank;

import neuralid.backend.db.BankSession;
import neuralid.backend.db.BankSessionRepository;
import neuralid.backend.db.EventType;
import neuralid.backend.db.InteractionEventRepository;
import neuralid.backend.db.NewInteractionEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Oturumun cihaz bilgisini (fare/trackpad seçimi, ekran boyutu, devicePixelRatio) fare testi segmentinin
 * MOUSE_DEVICE olayından bank_session'a yazar. İlk fare testi yazar; sonrakiler değiştirmez (seçim sekme
 * boyunca aynıdır). Farklıysa uyarı loglanır.
 */
@Service
public class InputDeviceService {

    private static final Logger log = LoggerFactory.getLogger(InputDeviceService.class);

    private final BankSessionRepository bankSessionRepository;
    private final InteractionEventRepository eventRepository;

    public InputDeviceService(BankSessionRepository bankSessionRepository, InteractionEventRepository eventRepository) {
        this.bankSessionRepository = bankSessionRepository;
        this.eventRepository = eventRepository;
    }

    @Transactional
    public void record(UUID bankSessionId, UUID sessionId) {
        InputDevice device = eventRepository.findBySessionIdOrdered(sessionId).stream()
                .filter(e -> e.eventType() == EventType.MOUSE_DEVICE)
                .map(NewInteractionEvent::value)
                .map(InputDevice::parse)
                .findFirst().orElse(null);
        if (device == null) {
            return;
        }
        BankSession session = bankSessionRepository.findByIdForUpdate(bankSessionId).orElse(null);
        if (session == null) {
            return;
        }
        if (session.getInputDevice() == null) {
            session.recordInputDevice(device.choice(), device.screenWidth(), device.screenHeight(),
                    device.devicePixelRatio());
        } else if (!session.getInputDevice().equals(device.choice())) {
            log.warn("Bank session {}: input device {} in segment {}, session already has {}",
                    bankSessionId, device.choice(), sessionId, session.getInputDevice());
        }
    }
}
