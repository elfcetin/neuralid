package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;

import java.util.List;
import java.util.Set;

/**
 * Template Method: tüm görev tipleri için ortak özellikleri hesaplar, sonra
 * {@link #addTaskSpecificFeatures} kancasıyla alt sınıfın tipe özel özelliklerini ekler.
 *
 * <p>Olay yorumlama kuralları (frontend Logger / TaskView / keyCategory.js ile uyumlu):
 * <ul>
 *   <li>KEYSTROKE.value = tuşun kendisi değil kategorisi (KVKK): LETTER, DIGIT, SPACE,
 *       PUNCTUATION, ENTER, MODIFIER, NAVIGATION, OTHER. Yazı sayılanlar
 *       {@link #TYPING_CATEGORIES}.</li>
 *   <li>KEY_UP.value = bırakılan tuşun kategorisi (DELETION dahil). Dwell time için;
 *       ortak özelliklerde eylem sayılmaz.</li>
 *   <li>DELETION = Backspace veya Delete (value null).</li>
 *   <li>PAUSE.value = önceki eylemden bu yana geçen ms (≥ 2000). Bir PAUSE her zaman onu
 *       tetikleyen olaydan hemen önce loglanır. Fare hareketi PAUSE'u kesmez.</li>
 *   <li>MOUSE_MOVE.value = "x,y" (görev kartına göre px, en fazla 100 ms'de bir).
 *       Ortak özelliklerde eylem sayılmaz.</li>
 *   <li>MOUSE_CLICK.value = tıklanan elemanın id'si, yoksa tagName.</li>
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

    // Frontend Logger.PAUSE_THRESHOLD_MS ile aynı olmalı
    static final long PAUSE_THRESHOLD_MS = 2000;

    // Yazı sayılan tuş kategorileri (frontend keyCategory.js)
    static final Set<String> TYPING_CATEGORIES = Set.of("LETTER", "DIGIT", "SPACE", "PUNCTUATION");
    static final String DIGIT_CATEGORY = "DIGIT";
    static final String NAVIGATION_CATEGORY = "NAVIGATION";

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
        List<NewInteractionEvent> events = context.events();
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
    }

    // Sunucu saatine göre başlangıç → submit süresi
    static long completionTimeMs(ExtractionContext context) {
        return Math.max(0, context.submittedAtMs() - context.startedAtMs());
    }

    /**
     * Oturum başından ilk gerçek eyleme (PAUSE, KEY_UP, MOUSE_MOVE olmayan ilk olay) kadar geçen süre.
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
            if (NON_ACTION_TYPES.contains(event.eventType())) {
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
