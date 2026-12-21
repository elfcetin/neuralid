package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Popülasyon kurallarının ham ölçümleri. Davranış vektöründen değil doğrudan olaylardan hesaplanır:
 * profil gerektirmez ve özellik setinin değişmesinden etkilenmez.
 *
 * @param pastedFields         yapıştırma yapılan alanlar
 * @param typing               en az bir flight'ı olan alanların yazma ritmi
 * @param passwordHesitationMs şifre alanına odaklanmadan ilk tuşa kadar geçen süre; ölçülemiyorsa null
 * @param pasteCount           segmentteki tüm yapıştırmalar, alan bilinmese de (testlerin alanları
 *                             {@link BankField}'ta yoktur)
 * @param mouse                fare testinde hareketlerin kusursuzluğu (BOT_MOUSE); diğer segmentlerde null
 */
public record SegmentSignals(Set<BankField> pastedFields, Map<BankField, Typing> typing, Long passwordHesitationMs,
                             int pasteCount, MouseSignals mouse) {

    // Fare ölçümü olmayan (klavye) segment
    public SegmentSignals(Set<BankField> pastedFields, Map<BankField, Typing> typing, Long passwordHesitationMs,
                          int pasteCount) {
        this(pastedFields, typing, passwordHesitationMs, pasteCount, null);
    }

    // Bir alandaki flight'ların sayısı, ortalaması ve değişim katsayısı (std / ortalama; ortalama 0 ise 0)
    public record Typing(int flights, double meanMs, double cv) {
    }

    public static SegmentSignals of(TaskType segment, List<NewInteractionEvent> events) {
        return new SegmentSignals(pastedFields(events), typing(events), passwordHesitation(events),
                (int) SegmentFeatures.pasteCount(events), MouseSignals.of(segment, events));
    }

    // PASTE.value = "<alan>:<karakter sayısı>"
    private static Set<BankField> pastedFields(List<NewInteractionEvent> events) {
        Set<BankField> fields = EnumSet.noneOf(BankField.class);
        for (NewInteractionEvent e : events) {
            if (e.eventType() == EventType.PASTE && e.value() != null) {
                BankField field = BankField.fromId(e.value().split(":", 2)[0]);
                if (field != null) {
                    fields.add(field);
                }
            }
        }
        return fields;
    }

    private static Map<BankField, Typing> typing(List<NewInteractionEvent> events) {
        FieldEvents split = FieldEvents.split(events);
        Map<BankField, Typing> result = new EnumMap<>(BankField.class);
        for (BankField field : BankField.values()) {
            List<Long> flights = new ArrayList<>();
            split.visits(field).forEach(visit -> flights.addAll(AbstractFeatureExtractor.flightTimes(visit)));
            if (!flights.isEmpty()) {
                double mean = AbstractFeatureExtractor.mean(flights);
                double cv = mean == 0 ? 0 : AbstractFeatureExtractor.std(flights) / mean;
                result.put(field, new Typing(flights.size(), mean, cv));
            }
        }
        return result;
    }

    /**
     * Şifre alanına odaklanmadan oradaki ilk tuşa kadar. Sekmeden çıkıp dönmek (şifreyi başka yerden
     * bakmak) tarayıcıda alana yeni bir FOCUS de üretir; araya başka alan girmediyse süre ilk odaktan
     * sayılır. Yalnızca gezinme tuşu (Tab) yazmaya başlamak sayılmaz. İlk tuştan önce yapıştırma
     * yapıldıysa yazma tereddüdü ölçülemez.
     */
    private static Long passwordHesitation(List<NewInteractionEvent> events) {
        Long focusedAt = null;
        for (NewInteractionEvent e : events) {
            if (e.eventType() == EventType.FOCUS) {
                if (FieldEvents.isTabReturn(e)) {
                    continue;
                }
                if (BankField.fromId(e.value()) != BankField.PASSWORD) {
                    focusedAt = null;
                } else if (focusedAt == null) {
                    focusedAt = e.timestamp();
                }
            } else if (focusedAt != null) {
                if (e.eventType() == EventType.PASTE) {
                    return null;
                }
                boolean navigation = e.eventType() == EventType.KEYSTROKE
                        && KeyCategories.NAVIGATION.equals(KeyCategories.categoryOf(e.value()));
                if (AbstractFeatureExtractor.isKeyDown(e) && !navigation) {
                    return Math.max(0, e.timestamp() - focusedAt);
                }
            }
        }
        return null;
    }
}
