package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;

import java.util.List;

// NeuralBank segmentlerinin (LOGIN, DASHBOARD, TRANSFER) paylaştığı sayımlar
public final class SegmentFeatures {

    // Yapıştırma sayısı (PASTE olayı)
    public static final String PASTE_COUNT = "pasteCount";
    // Başka tarayıcı sekmesine / pencereye gidip dönme sayısı (FOCUS "page")
    public static final String TAB_SWITCH_COUNT = "tabSwitchCount";

    private SegmentFeatures() {
    }

    static long pasteCount(List<NewInteractionEvent> events) {
        return events.stream().filter(e -> e.eventType() == EventType.PASTE).count();
    }

    static long tabSwitchCount(List<NewInteractionEvent> events) {
        return events.stream().filter(FieldEvents::isTabReturn).count();
    }
}
