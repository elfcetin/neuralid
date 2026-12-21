package neuralid.backend.db;

/**
 * @param keyCode tuş olaylarında KeyboardEvent.code (fiziksel tuş, ör. "Digit7", "Numpad7"); yalnızca hassas
 *                olmayan alanlarda gelir (V13). Şifre ve kullanıcı adı alanlarında, eski olaylarda ve tuş
 *                dışı olaylarda null.
 */
public record NewInteractionEvent(
        EventType eventType,
        long timestamp,
        String value,
        int sequenceNo,
        String keyCode
) {
    public NewInteractionEvent(EventType eventType, long timestamp, String value, int sequenceNo) {
        this(eventType, timestamp, value, sequenceNo, null);
    }
}
