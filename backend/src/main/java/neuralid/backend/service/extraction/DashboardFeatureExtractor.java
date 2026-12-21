package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * DASHBOARD segmenti: ilk eylem gecikmesi, fare hızı ve düzlüğü, menüye hareket süresi.
 *
 * <p>Sayfada metin alanı yoktur. Klavye özellikleri ve pasteCount burada hep 0 olur ve skorun
 * ortalamasını seyreltirdi; bu yüzden vektöre konmaz.
 *
 * <p>{@link MouseFeatureExtractor#TARGET_MOVE_TIME_MEAN_MS}: fare testinde iki hedef tıklaması arası
 * süreydi. Burada genellikle tek menü tıklaması olduğundan başlangıç, tıklamadan önceki son hareket
 * parçasının ({@link AbstractFeatureExtractor#MOUSE_SEGMENT_GAP_MS}) ilk noktasıdır; sayfayı okurken
 * geçen süre girmez. Önceki tıklamadan sonra fare hareketi olmayan (ör. klavyeyle seçilen) menü
 * atlanır; hiç örnek yoksa 0.
 */
@Component
public class DashboardFeatureExtractor implements FeatureExtractor {

    // Menü düğmelerinin id öneki (frontend DashboardPage: menu-transfer, menu-cards, …)
    static final String MENU_ID_PREFIX = "menu-";

    @Override
    public TaskType supportedTaskType() {
        return TaskType.DASHBOARD;
    }

    @Override
    public FeatureVector extract(ExtractionContext context) {
        List<NewInteractionEvent> events = context.events();
        FeatureVector.Builder builder = FeatureVector.builder();
        builder.put(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS,
                AbstractFeatureExtractor.firstActionLatencyMs(context));
        AbstractFeatureExtractor.putMouseFeatures(events, builder);
        return builder
                .put(MouseFeatureExtractor.TARGET_MOVE_TIME_MEAN_MS,
                        AbstractFeatureExtractor.mean(menuMoveTimes(events)))
                .put(SegmentFeatures.TAB_SWITCH_COUNT, SegmentFeatures.tabSwitchCount(events))
                .build();
    }

    static List<Long> menuMoveTimes(List<NewInteractionEvent> events) {
        List<Long> times = new ArrayList<>();
        int afterLastClick = 0;
        for (int i = 0; i < events.size(); i++) {
            NewInteractionEvent event = events.get(i);
            if (event.eventType() != EventType.MOUSE_CLICK) {
                continue;
            }
            if (event.value() != null && event.value().startsWith(MENU_ID_PREFIX)) {
                var segments = AbstractFeatureExtractor.mouseSegments(events.subList(afterLastClick, i));
                if (!segments.isEmpty()) {
                    times.add(Math.max(0, event.timestamp() - segments.getLast().getFirst().timestamp()));
                }
            }
            afterLastClick = i + 1;
        }
        return times;
    }
}
