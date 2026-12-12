package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bir segmentin olaylarını FOCUS işaretlerinden form alanlarına böler.
 *
 * <p>Kurallar:
 * <ul>
 *   <li>Bir alanın FOCUS'undan sonraki FOCUS'a kadar gelen olaylar o alana aittir; bu aralık bir
 *       "ziyaret"tir. Aynı alana dönülürse yeni ziyaret açılır. Süreler ziyaret içinde hesaplanır;
 *       böylece başka alanda geçen zaman alanın yazma süresine ya da duraksamasına karışmaz.</li>
 *   <li>İlk FOCUS'tan önceki ve bilinmeyen bir id'ye FOCUS'tan sonraki olaylar hiçbir alana girmez.</li>
 *   <li>Sekmeye dönüş ({@link #TAB_RETURN_ID}) bir alan değildir, ziyareti bölmez.</li>
 *   <li>KEY_UP, basıldığı alana aittir: Tab bir alanda basılıp sonrakinde bırakılır. Geçerli ziyarette
 *       eşi olmayan KEY_UP, en fazla {@link AbstractFeatureExtractor#MAX_DWELL_MS} önce basılmışsa
 *       önceki ziyarete yazılır; aksi hâlde yalnızca bu ziyarette basış varsa tutulur.</li>
 * </ul>
 */
final class FieldEvents {

    // Tarayıcı sekmesine geri dönüş: FOCUS.value = "page"
    static final String TAB_RETURN_ID = "page";

    private final Map<BankField, List<List<NewInteractionEvent>>> visits;

    private FieldEvents(Map<BankField, List<List<NewInteractionEvent>>> visits) {
        this.visits = visits;
    }

    // Alanın ziyaretleri, sırasıyla; alana hiç odaklanılmadıysa boş liste
    List<List<NewInteractionEvent>> visits(BankField field) {
        return visits.getOrDefault(field, List.of());
    }

    static boolean isTabReturn(NewInteractionEvent event) {
        return event.eventType() == EventType.FOCUS && TAB_RETURN_ID.equals(event.value());
    }

    private static final class Visit {
        final List<NewInteractionEvent> events = new ArrayList<>();
        // Kategori → henüz bırakılmamış basışların zamanı
        final Map<String, Deque<Long>> pending = new HashMap<>();
        boolean hasKeyDown;

        // Bekleyen en eski aynı kategorili basışı alır; yoksa null
        Long release(String category) {
            Deque<Long> downs = pending.get(category);
            return downs == null ? null : downs.pollFirst();
        }
    }

    static FieldEvents split(List<NewInteractionEvent> events) {
        Map<BankField, List<List<NewInteractionEvent>>> visits = new EnumMap<>(BankField.class);
        Visit previous = null;
        Visit current = null;

        for (NewInteractionEvent event : events) {
            if (event.eventType() == EventType.FOCUS) {
                if (isTabReturn(event)) {
                    continue;
                }
                previous = current;
                BankField field = BankField.fromId(event.value());
                current = field == null ? null : new Visit();
                if (current != null) {
                    visits.computeIfAbsent(field, f -> new ArrayList<>()).add(current.events);
                }
            } else if (event.eventType() == EventType.KEY_UP) {
                String category = KeyCategories.categoryOf(event.value());
                if (current != null && current.release(category) != null) {
                    current.events.add(event);
                    continue;
                }
                Long down = previous == null ? null : previous.release(category);
                if (down != null && event.timestamp() - down <= AbstractFeatureExtractor.MAX_DWELL_MS) {
                    previous.events.add(event);
                } else if (current != null && current.hasKeyDown) {
                    current.events.add(event);
                }
            } else if (current != null) {
                current.events.add(event);
                if (AbstractFeatureExtractor.isKeyDown(event)) {
                    String category = AbstractFeatureExtractor.isDeletion(event)
                            ? KeyCategories.DELETION : KeyCategories.categoryOf(event.value());
                    current.pending.computeIfAbsent(category, c -> new ArrayDeque<>()).addLast(event.timestamp());
                    current.hasKeyDown = true;
                }
            }
        }
        return new FieldEvents(visits);
    }
}
