package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Template Method: tüm görev tipleri için ortak özellikleri hesaplar, sonra
 * {@link #addTaskSpecificFeatures} kancasıyla alt sınıfın tipe özel özelliklerini ekler.
 *
 * <p>Olay yorumlama kuralları (frontend Logger / TaskView / keyCategory.js ile uyumlu):
 * <ul>
 *   <li>KEYSTROKE.value = ham tuş ({@code KeyboardEvent.key}; V5 öncesi veride ve CODE_ENTRY'de
 *       kategori). Ortak özellikler {@link ExtractionContext#categorized()} ile kategoriye çevrilmiş
 *       olayları kullanır: LETTER, DIGIT, SPACE, PUNCTUATION, ENTER, MODIFIER, NAVIGATION, OTHER.
 *       Yazı sayılanlar {@link #TYPING_CATEGORIES}.</li>
 *   <li>KEY_UP.value = bırakılan tuş (aynı kural; kategoride DELETION dahil). Dwell time için;
 *       ortak özelliklerde eylem sayılmaz.</li>
 *   <li>DELETION = Backspace veya Delete (value null).</li>
 *   <li>PAUSE.value = önceki eylemden bu yana geçen ms (≥ 2000). Bir PAUSE her zaman onu
 *       tetikleyen olaydan hemen önce loglanır. Fare hareketi PAUSE'u kesmez.</li>
 *   <li>MOUSE_MOVE.value = "x,y" (görev kartına göre px, en fazla 100 ms'de bir).
 *       Ortak özelliklerde eylem sayılmaz.</li>
 *   <li>MOUSE_CLICK.value = tıklanan elemanın id'si, yoksa tagName.</li>
 * </ul>
 *
 * <p>Motor özellikleri (istemci zaman damgalarıyla):
 * <ul>
 *   <li>Dwell = KEY_UP − basış. Her KEYSTROKE/DELETION, kendisinden sonraki henüz eşleşmemiş
 *       ilk aynı kategorili KEY_UP ile eşleşir (DELETION ↔ "DELETION"); [0, {@link #MAX_DWELL_MS}]
 *       dışı atılır.</li>
 *   <li>Flight = sonraki basış − KEY_UP. Her KEY_UP, ondan sonraki ilk KEYSTROKE/DELETION ile
 *       eşleşir (aradaki diğer olaylar atlanır); [0, {@link #MAX_FLIGHT_MS}] dışı atılır.</li>
 *   <li>Fare: MOUSE_MOVE noktaları, aralarındaki süre (0, {@link #MOUSE_SEGMENT_GAP_MS}] ise aynı
 *       parçadadır. Hız = ardışık iki nokta arası mesafe / süre (px/ms). Düzlük = en az 3 noktalı
 *       parçada uç noktalar arası düz mesafe / toplam yol (1.0 = dümdüz).</li>
 *   <li>Std = popülasyon standart sapması; hiç örnek yoksa ortalama ve std 0.0.</li>
 * </ul>
 */
public abstract class AbstractFeatureExtractor implements FeatureExtractor {

    // Ortak özellik isimleri (behavior_vector.feature_names'teki sıra budur)
    public static final String COMPLETION_TIME_MS = "completionTimeMs";
    public static final String FIRST_ACTION_LATENCY_MS = "firstActionLatencyMs";
    public static final String WRITING_DELETING_RATIO = "writingDeletingRatio";
    public static final String BACKTRACKING_FREQUENCY = "backtrackingFrequency";
    public static final String PAUSE_COUNT = "pauseCount";
    public static final String MEAN_HESITATION_MS = "meanHesitationMs";
    public static final String NAVIGATION_COUNT = "navigationCount";
    public static final String DWELL_MEAN_MS = "dwellMeanMs";
    public static final String DWELL_STD_MS = "dwellStdMs";
    public static final String FLIGHT_MEAN_MS = "flightMeanMs";
    public static final String FLIGHT_STD_MS = "flightStdMs";
    public static final String MOUSE_SPEED_MEAN = "mouseSpeedMean";
    public static final String MOUSE_SPEED_STD = "mouseSpeedStd";
    public static final String MOUSE_STRAIGHTNESS_MEAN = "mouseStraightnessMean";

    // Frontend Logger.PAUSE_THRESHOLD_MS ile aynı olmalı
    static final long PAUSE_THRESHOLD_MS = 2000;

    // Bundan uzun basılı tutma tuş vuruşu değil (takılı kalma / kaçırılmış KEY_UP)
    static final long MAX_DWELL_MS = 1000;
    // Bundan uzun tuşlar arası süre motor değil düşünme (PAUSE) sayılır
    static final long MAX_FLIGHT_MS = 2000;
    // Ardışık iki MOUSE_MOVE arası bundan uzunsa fare durmuştur: yeni hareket parçası
    static final long MOUSE_SEGMENT_GAP_MS = 300;

    // KEY_UP tarafında Backspace/Delete'in kategorisi (frontend keyCategory.js)
    static final String DELETION_CATEGORY = KeyCategories.DELETION;

    // Yazı sayılan tuş kategorileri (frontend keyCategory.js)
    static final Set<String> TYPING_CATEGORIES = Set.of(
            KeyCategories.LETTER, KeyCategories.DIGIT, KeyCategories.SPACE, KeyCategories.PUNCTUATION);
    static final String DIGIT_CATEGORY = KeyCategories.DIGIT;
    static final String NAVIGATION_CATEGORY = KeyCategories.NAVIGATION;

    // Eylem sayılmayan olaylar: süre bilgisi (PAUSE) ve pasif sinyaller (KEY_UP, MOUSE_MOVE)
    static final Set<EventType> NON_ACTION_TYPES = Set.of(EventType.PAUSE, EventType.KEY_UP, EventType.MOUSE_MOVE);

    // Cevap kutusunun id'si (TaskView: <input id="answer">); üzerine tıklamak imleci taşır
    static final String ANSWER_INPUT_ID = "answer";

    @Override
    public final FeatureVector extract(ExtractionContext context) {
        FeatureVector.Builder builder = FeatureVector.builder();
        addCommonFeatures(context, builder);
        addTaskSpecificFeatures(context, builder);
        return builder.build();
    }

    // Kanca: alt sınıflar tipe özel özellikleri ekler
    protected abstract void addTaskSpecificFeatures(ExtractionContext context, FeatureVector.Builder builder);

    private void addCommonFeatures(ExtractionContext context, FeatureVector.Builder builder) {
        List<NewInteractionEvent> events = context.categorized();
        List<NewInteractionEvent> input = inputEvents(events);

        long characters = input.stream().filter(AbstractFeatureExtractor::isCharacterKeystroke).count();
        long deletions = input.size() - characters;

        builder.put(COMPLETION_TIME_MS, completionTimeMs(context));
        builder.put(FIRST_ACTION_LATENCY_MS, firstActionLatencyMs(context));
        // Sıfıra bölmeyi önlemek için payda en az 1: hiç silme yoksa oran = yazılan karakter sayısı
        builder.put(WRITING_DELETING_RATIO, (double) characters / Math.max(1, deletions));
        builder.put(BACKTRACKING_FREQUENCY, input.isEmpty() ? 0.0 : (double) deletionBursts(input) / input.size());

        List<Long> pauses = pauseDurations(events);
        builder.put(PAUSE_COUNT, pauses.size());
        builder.put(MEAN_HESITATION_MS, pauses.stream().mapToLong(Long::longValue).average().orElse(0.0));

        builder.put(NAVIGATION_COUNT, events.stream().filter(AbstractFeatureExtractor::isNavigation).count());

        List<Long> dwells = dwellTimes(events);
        builder.put(DWELL_MEAN_MS, mean(dwells));
        builder.put(DWELL_STD_MS, std(dwells));

        List<Long> flights = flightTimes(events);
        builder.put(FLIGHT_MEAN_MS, mean(flights));
        builder.put(FLIGHT_STD_MS, std(flights));

        putMouseFeatures(events, builder);
    }

    // Fare hızı (ortalama, sapma) ve düzlüğü; NeuralBank segmentleri de kullanır
    static void putMouseFeatures(List<NewInteractionEvent> events, FeatureVector.Builder builder) {
        List<List<MousePoint>> segments = mouseSegments(events);
        List<Double> speeds = mouseSpeeds(segments);
        builder.put(MOUSE_SPEED_MEAN, mean(speeds));
        builder.put(MOUSE_SPEED_STD, std(speeds));
        builder.put(MOUSE_STRAIGHTNESS_MEAN, mean(mouseStraightness(segments)));
    }

    // Sunucu saatine göre başlangıç → submit süresi
    static long completionTimeMs(ExtractionContext context) {
        return Math.max(0, context.submittedAtMs() - context.startedAtMs());
    }

    /**
     * Oturum başından ilk gerçek eyleme (PAUSE, KEY_UP, MOUSE_MOVE ve sekmeye dönüş olmayan ilk olay)
     * kadar geçen süre.
     *
     * <p>Logger oturum başında saati başlatır; ilk etkileşim 2 sn'den geç gelirse önüne
     * değeri tam olarak bu gecikme olan bir PAUSE yazar. O durumda değer istemci saatiyle
     * kesindir. PAUSE yoksa gecikme eşikten kısadır ve sunucu startedAt'ine göre hesaplanıp
     * [0, eşik] aralığına sıkıştırılır (istemci/sunucu saat farkına karşı).
     * Hiç etkileşim yoksa completionTimeMs döner.
     */
    static long firstActionLatencyMs(ExtractionContext context) {
        List<NewInteractionEvent> events = context.events();
        for (int i = 0; i < events.size(); i++) {
            NewInteractionEvent event = events.get(i);
            if (NON_ACTION_TYPES.contains(event.eventType()) || FieldEvents.isTabReturn(event)) {
                continue;
            }
            if (i > 0 && events.get(i - 1).eventType() == EventType.PAUSE) {
                Long gap = parseMillis(events.get(i - 1).value());
                if (gap != null) {
                    return gap;
                }
            }
            long serverRelative = event.timestamp() - context.startedAtMs();
            return Math.clamp(serverRelative, 0, PAUSE_THRESHOLD_MS);
        }
        return completionTimeMs(context);
    }

    // Yazı/silme olayları: yazı kategorisindeki KEYSTROKE'lar ve DELETION'lar, sırası korunarak
    static List<NewInteractionEvent> inputEvents(List<NewInteractionEvent> events) {
        return events.stream()
                .filter(e -> isCharacterKeystroke(e) || isDeletion(e))
                .toList();
    }

    // Yazmadan silmeye geçiş sayısı: karakterden hemen sonra gelen her DELETION yeni bir geri dönüş başlatır
    static int deletionBursts(List<NewInteractionEvent> input) {
        int bursts = 0;
        for (int i = 1; i < input.size(); i++) {
            if (isDeletion(input.get(i)) && isCharacterKeystroke(input.get(i - 1))) {
                bursts++;
            }
        }
        return bursts;
    }

    static List<Long> pauseDurations(List<NewInteractionEvent> events) {
        return events.stream()
                .filter(e -> e.eventType() == EventType.PAUSE)
                .map(e -> parseMillis(e.value()))
                .filter(v -> v != null && v >= 0)
                .toList();
    }

    static boolean isCharacterKeystroke(NewInteractionEvent event) {
        return event.eventType() == EventType.KEYSTROKE
                && TYPING_CATEGORIES.contains(event.value());
    }

    static boolean isDeletion(NewInteractionEvent event) {
        return event.eventType() == EventType.DELETION;
    }

    static boolean isNavigation(NewInteractionEvent event) {
        return switch (event.eventType()) {
            case KEYSTROKE -> NAVIGATION_CATEGORY.equals(event.value());
            case MOUSE_CLICK -> ANSWER_INPUT_ID.equals(event.value());
            default -> false;
        };
    }

    /**
     * Basılı tutma süreleri. Olaylar sırayla gezilir; her basış kategorisinin kuyruğuna girer,
     * her KEY_UP aynı kategorideki en eski bekleyen basışı alır. Bu, her basışı kendisinden
     * sonraki henüz eşleşmemiş ilk aynı kategorili KEY_UP ile eşleştirmekle aynıdır.
     * Basışı olmayan KEY_UP ve KEY_UP'ı olmayan basış atlanır.
     */
    static List<Long> dwellTimes(List<NewInteractionEvent> events) {
        Map<String, Deque<Long>> pendingByCategory = new HashMap<>();
        List<Long> dwells = new ArrayList<>();
        for (NewInteractionEvent event : events) {
            if (event.eventType() == EventType.KEY_UP) {
                Deque<Long> pending = event.value() == null ? null : pendingByCategory.get(event.value());
                if (pending != null && !pending.isEmpty()) {
                    long dwell = event.timestamp() - pending.removeFirst();
                    if (dwell >= 0 && dwell <= MAX_DWELL_MS) {
                        dwells.add(dwell);
                    }
                }
            } else {
                String category = keyDownCategory(event);
                if (category != null) {
                    pendingByCategory.computeIfAbsent(category, c -> new ArrayDeque<>()).addLast(event.timestamp());
                }
            }
        }
        return dwells;
    }

    // Her KEY_UP'tan sonraki ilk basışa kadar geçen süreler (aradaki diğer olay tipleri atlanır)
    static List<Long> flightTimes(List<NewInteractionEvent> events) {
        List<Long> openKeyUps = new ArrayList<>();
        List<Long> flights = new ArrayList<>();
        for (NewInteractionEvent event : events) {
            if (event.eventType() == EventType.KEY_UP) {
                openKeyUps.add(event.timestamp());
            } else if (isKeyDown(event)) {
                for (long keyUp : openKeyUps) {
                    long flight = event.timestamp() - keyUp;
                    if (flight >= 0 && flight <= MAX_FLIGHT_MS) {
                        flights.add(flight);
                    }
                }
                openKeyUps.clear();
            }
        }
        return flights;
    }

    // Basış = KEYSTROKE veya DELETION
    static boolean isKeyDown(NewInteractionEvent event) {
        return event.eventType() == EventType.KEYSTROKE || isDeletion(event);
    }

    // Basışın KEY_UP tarafındaki kategorisi; kategorisi olmayan KEYSTROKE ve diğer olaylar için null
    static String keyDownCategory(NewInteractionEvent event) {
        if (isDeletion(event)) {
            return DELETION_CATEGORY;
        }
        return event.eventType() == EventType.KEYSTROKE ? event.value() : null;
    }

    record MousePoint(long timestamp, double x, double y) {
        double distanceTo(MousePoint other) {
            return Math.hypot(other.x - x, other.y - y);
        }
    }

    // MOUSE_MOVE noktalarını parçalara böler: önceki noktadan süre (0, MOUSE_SEGMENT_GAP_MS] değilse yeni parça
    static List<List<MousePoint>> mouseSegments(List<NewInteractionEvent> events) {
        List<List<MousePoint>> segments = new ArrayList<>();
        List<MousePoint> current = null;
        MousePoint previous = null;
        for (NewInteractionEvent event : events) {
            if (event.eventType() != EventType.MOUSE_MOVE) {
                continue;
            }
            MousePoint point = parseMousePoint(event);
            if (point == null) {
                continue;
            }
            long dt = previous == null ? 0 : point.timestamp() - previous.timestamp();
            if (current == null || dt <= 0 || dt > MOUSE_SEGMENT_GAP_MS) {
                current = new ArrayList<>();
                segments.add(current);
            }
            current.add(point);
            previous = point;
        }
        return segments;
    }

    // Her parçadaki ardışık nokta çiftleri için hız (px/ms)
    static List<Double> mouseSpeeds(List<List<MousePoint>> segments) {
        List<Double> speeds = new ArrayList<>();
        for (List<MousePoint> segment : segments) {
            for (int i = 1; i < segment.size(); i++) {
                MousePoint a = segment.get(i - 1);
                MousePoint b = segment.get(i);
                speeds.add(a.distanceTo(b) / (b.timestamp() - a.timestamp()));
            }
        }
        return speeds;
    }

    // En az 3 noktalı ve yolu > 0 olan her parça için uç noktalar arası düz mesafe / toplam yol
    static List<Double> mouseStraightness(List<List<MousePoint>> segments) {
        List<Double> values = new ArrayList<>();
        for (List<MousePoint> segment : segments) {
            if (segment.size() < 3) {
                continue;
            }
            double path = 0;
            for (int i = 1; i < segment.size(); i++) {
                path += segment.get(i - 1).distanceTo(segment.get(i));
            }
            if (path > 0) {
                values.add(segment.getFirst().distanceTo(segment.getLast()) / path);
            }
        }
        return values;
    }

    // "x,y" → nokta; bozuk ya da sonlu olmayan değer için null
    static MousePoint parseMousePoint(NewInteractionEvent event) {
        String value = event.value();
        if (value == null) {
            return null;
        }
        String[] parts = value.split(",", -1);
        if (parts.length != 2) {
            return null;
        }
        try {
            double x = Double.parseDouble(parts[0].trim());
            double y = Double.parseDouble(parts[1].trim());
            if (!Double.isFinite(x) || !Double.isFinite(y)) {
                return null;
            }
            return new MousePoint(event.timestamp(), x, y);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static double mean(List<? extends Number> values) {
        return values.stream().mapToDouble(Number::doubleValue).average().orElse(0.0);
    }

    // Popülasyon standart sapması; boş liste için 0.0
    static double std(List<? extends Number> values) {
        if (values.isEmpty()) {
            return 0.0;
        }
        double mean = mean(values);
        double sumSquares = values.stream()
                .mapToDouble(v -> (v.doubleValue() - mean) * (v.doubleValue() - mean))
                .sum();
        return Math.sqrt(sumSquares / values.size());
    }

    static Long parseMillis(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
