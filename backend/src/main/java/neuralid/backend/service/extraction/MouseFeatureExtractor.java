package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Fare testi: kare alanda sırayla 8 hedefe tıklama, ardından "kaydırarak doğrula" slider'ı.
 * Klavye kullanılmadığından ortak (klavye) özellikleri yoktur; {@link FeatureExtractor}'ı doğrudan uygular.
 *
 * <p>Olaylar (frontend MouseView):
 * <ul>
 *   <li>Hedef aşaması MOUSE_MOVE.value = "x,y": hedef alanına göre yüzde (alan kare olduğundan x ve y
 *       aynı ölçekte). Her tıklamadan hemen önce tıklama noktası bir MOUSE_MOVE olarak yazılır.</li>
 *   <li>MOUSE_CLICK.value = tıklanan hedefin id'si (yalnızca o an görünen hedef ilerletir); ıskalama
 *       "mouse-arena".</li>
 *   <li>Slider: MOUSE_DOWN / MOUSE_UP.value = "x,y", slider rayına göre yüzde. Son MOUSE_UP ve ondan
 *       önceki MOUSE_DOWN başarılı sürüklemedir.</li>
 * </ul>
 *
 * <p>Özellikler (yüzde birimi = alan kenarının %'si):
 * <ul>
 *   <li>{@link #TARGET_MOVE_TIME_MEAN_MS} / {@link #TARGET_MOVE_TIME_STD_MS}: ardışık iki hedef tıklaması
 *       arası süre (8 hedefte 7 aralık).</li>
 *   <li>{@link #TRAJECTORY_STRAIGHTNESS_MEAN}: ardışık iki tıklama arası; tıklama noktaları arası düz mesafe /
 *       aradaki MOUSE_MOVE noktalarından geçen yol (1.0 = dümdüz). Yolu 0 olan aralık atlanır.</li>
 *   <li>{@link #OVERSHOOT_COUNT}: hedefe tıklamadan önce hedef dairesine girip yeniden çıkma sayısı, tüm
 *       hedefler toplamı.</li>
 *   <li>{@link #CLICK_ERROR_MEAN}: tıklama noktasının hedef merkezine uzaklığı ortalaması.</li>
 *   <li>{@link #SLIDER_DRAG_TIME_MS}, {@link #SLIDER_DRAG_SPEED}: başarılı sürüklemenin süresi ve yatay hızı
 *       (ray yüzdesi / saniye). Sürükleme yoksa 0.</li>
 * </ul>
 */
@Component
public class MouseFeatureExtractor implements FeatureExtractor {

    public static final String TARGET_MOVE_TIME_MEAN_MS = "targetMoveTimeMeanMs";
    public static final String TARGET_MOVE_TIME_STD_MS = "targetMoveTimeStdMs";
    public static final String TRAJECTORY_STRAIGHTNESS_MEAN = "trajectoryStraightnessMean";
    public static final String OVERSHOOT_COUNT = "overshootCount";
    public static final String CLICK_ERROR_MEAN = "clickErrorMean";
    public static final String SLIDER_DRAG_TIME_MS = "sliderDragTimeMs";
    public static final String SLIDER_DRAG_SPEED = "sliderDragSpeed";

    // İçerikte yarıçap yoksa (alan kenarının %'si)
    static final double DEFAULT_RADIUS = 5.0;

    private static final ObjectMapper JSON = new ObjectMapper();

    record Target(String id, double x, double y) {
    }

    record Layout(List<Target> targets, double radius) {
    }

    @Override
    public TaskType supportedTaskType() {
        return TaskType.MOUSE;
    }

    @Override
    public FeatureVector extract(ExtractionContext context) {
        Layout layout = parseLayout(context.taskContent());
        List<NewInteractionEvent> events = context.events();

        // Hedef tıklamaları: beklenen sıradaki hedefin id'siyle gelen MOUSE_CLICK'ler
        List<Long> clickTimes = new ArrayList<>();
        List<AbstractFeatureExtractor.MousePoint> clickPoints = new ArrayList<>();
        List<Double> clickErrors = new ArrayList<>();
        List<Double> straightness = new ArrayList<>();
        int overshoots = 0;

        int next = 0;
        boolean inside = false;
        AbstractFeatureExtractor.MousePoint last = null;
        double path = 0;

        for (NewInteractionEvent event : events) {
            if (next >= layout.targets().size()) {
                break;
            }
            Target target = layout.targets().get(next);
            if (event.eventType() == EventType.MOUSE_MOVE) {
                AbstractFeatureExtractor.MousePoint point = AbstractFeatureExtractor.parseMousePoint(event);
                if (point == null) {
                    continue;
                }
                if (last != null) {
                    path += last.distanceTo(point);
                }
                last = point;
                boolean nowInside = distance(point, target) <= layout.radius();
                if (inside && !nowInside) {
                    overshoots++;
                }
                inside = nowInside;
            } else if (event.eventType() == EventType.MOUSE_CLICK && target.id().equals(event.value())) {
                clickTimes.add(event.timestamp());
                if (last != null) {
                    clickErrors.add(distance(last, target));
                    if (!clickPoints.isEmpty() && clickPoints.getLast() != null && path > 0) {
                        straightness.add(clickPoints.getLast().distanceTo(last) / path);
                    }
                }
                clickPoints.add(last);
                // Yeni hedefe doğru hareket bu tıklama noktasından başlar
                path = 0;
                inside = false;
                next++;
            }
        }

        List<Long> moveTimes = new ArrayList<>();
        for (int i = 1; i < clickTimes.size(); i++) {
            moveTimes.add(clickTimes.get(i) - clickTimes.get(i - 1));
        }

        FeatureVector.Builder builder = FeatureVector.builder();
        builder.put(TARGET_MOVE_TIME_MEAN_MS, AbstractFeatureExtractor.mean(moveTimes));
        builder.put(TARGET_MOVE_TIME_STD_MS, AbstractFeatureExtractor.std(moveTimes));
        builder.put(TRAJECTORY_STRAIGHTNESS_MEAN, AbstractFeatureExtractor.mean(straightness));
        builder.put(OVERSHOOT_COUNT, overshoots);
        builder.put(CLICK_ERROR_MEAN, AbstractFeatureExtractor.mean(clickErrors));
        addSliderFeatures(events, builder);
        return builder.build();
    }

    // Son MOUSE_UP ve ondan önceki son MOUSE_DOWN
    private static void addSliderFeatures(List<NewInteractionEvent> events, FeatureVector.Builder builder) {
        AbstractFeatureExtractor.MousePoint down = null;
        AbstractFeatureExtractor.MousePoint lastDown = null;
        AbstractFeatureExtractor.MousePoint up = null;
        for (NewInteractionEvent event : events) {
            if (event.eventType() == EventType.MOUSE_DOWN) {
                lastDown = AbstractFeatureExtractor.parseMousePoint(event);
            } else if (event.eventType() == EventType.MOUSE_UP && lastDown != null) {
                AbstractFeatureExtractor.MousePoint point = AbstractFeatureExtractor.parseMousePoint(event);
                if (point != null) {
                    down = lastDown;
                    up = point;
                }
                lastDown = null;
            }
        }
        long time = down == null ? 0 : Math.max(0, up.timestamp() - down.timestamp());
        builder.put(SLIDER_DRAG_TIME_MS, time);
        builder.put(SLIDER_DRAG_SPEED, time == 0 ? 0.0 : (up.x() - down.x()) / time * 1000.0);
    }

    private static double distance(AbstractFeatureExtractor.MousePoint p, Target t) {
        return Math.hypot(p.x() - t.x(), p.y() - t.y());
    }

    static Layout parseLayout(String content) {
        if (content == null || content.isBlank()) {
            return new Layout(List.of(), DEFAULT_RADIUS);
        }
        JsonNode root = JSON.readTree(content);
        double radius = root.path("radius").asDouble(DEFAULT_RADIUS);
        List<Target> targets = new ArrayList<>();
        for (JsonNode node : root.path("targets")) {
            targets.add(new Target(node.path("id").asString(), node.path("x").asDouble(), node.path("y").asDouble()));
        }
        return new Layout(List.copyOf(targets), radius);
    }
}
