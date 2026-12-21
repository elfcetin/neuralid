package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SequencedSet;
import java.util.function.UnaryOperator;

/**
 * Klavye testi (sabit metni yazma). Ortak özelliklere ek olarak metne bağlı tuş dinamiği:
 * <ul>
 *   <li>{@code dwell_<c>}: metindeki her farklı karakter için basılı tutma süresi ortalaması.</li>
 *   <li>{@code flight_<a>_<b>}: metindeki her farklı ardışık karakter çifti için a'nın bırakılması →
 *       b'nin basılması süresi ortalaması.</li>
 * </ul>
 * İsimler metinde ilk görülme sırasıyla sabittir (önce tüm dwell'ler, sonra tüm flight'lar); hiç örneği
 * olmayan özellik 0.0'dır. Böylece her oturumun vektörü aynı uzunlukta ve sırada olur.
 *
 * <p>Eşleştirme kuralları (ham tuş, {@code KeyboardEvent.key}):
 * <ul>
 *   <li>Tuşlar Türkçe yerel ayarla küçük harfe çevrilerek karşılaştırılır: Shift önce bırakılınca
 *       "B" basılıp "b" bırakılabilir.</li>
 *   <li>Her basış, kendisinden sonraki henüz eşleşmemiş ilk aynı tuşlu KEY_UP ile eşleşir.</li>
 *   <li>Değiştirici tuşlar (Shift vb.) yok sayılır; aradaki silme, Enter, ok tuşu vb. çifti bozar.</li>
 *   <li>Dwell [0, {@link #MAX_DWELL_MS}] dışı atılır. Çift flight'ı hızlı yazımda (tuşlar üst üste
 *       binince) negatif olabilir: [−{@link #MAX_DWELL_MS}, {@link #MAX_FLIGHT_MS}] dışı atılır.</li>
 * </ul>
 */
@Component
public class TypingFeatureExtractor extends AbstractFeatureExtractor {

    // V5 seed'indeki metin; görev içeriği boş gelirse kullanılır
    public static final String DEFAULT_TEXT = "Bugün hava güzel, yarın da sınavım var.";

    public static final String DWELL_PREFIX = "dwell_";
    public static final String FLIGHT_PREFIX = "flight_";

    private static final Locale TURKISH = Locale.forLanguageTag("tr");

    @Override
    public TaskType supportedTaskType() {
        return TaskType.TYPING;
    }

    @Override
    protected void addTaskSpecificFeatures(ExtractionContext context, FeatureVector.Builder builder) {
        String text = context.taskContent().isBlank() ? DEFAULT_TEXT : context.taskContent();
        putTextFeatures(List.of(context.events()), text, "", builder);
    }

    /**
     * Sabit metnin karakter başına dwell ve çift başına flight özelliklerini {@code prefix} ile ekler.
     * Olaylar ham tuşlu olmalı; her liste alana bir ziyarettir ve çiftler ziyaret sınırını aşmaz.
     */
    static void putTextFeatures(List<List<NewInteractionEvent>> visits, String text, String prefix,
                                FeatureVector.Builder builder) {
        putLayoutFeatures(visits, TextLayout.of(text), prefix, builder);
    }

    /**
     * Aynı özellikler, yalnızca seçilen karakterler ve çiftler için (ör. paragrafta yeterince tekrar
     * edenler). Karakterler tek kod noktası ve küçük harf olmalı; çiftler {@code {a, b}}.
     */
    static void putTextFeatures(List<List<NewInteractionEvent>> visits, SequencedSet<String> characters,
                                List<String[]> pairs, String prefix, FeatureVector.Builder builder) {
        SequencedSet<String> pairKeys = new LinkedHashSet<>();
        pairs.forEach(ab -> pairKeys.add(pairKey(ab[0], ab[1])));
        putLayoutFeatures(visits, new TextLayout(new LinkedHashSet<>(characters), pairKeys), prefix, builder);
    }

    private static void putLayoutFeatures(List<List<NewInteractionEvent>> visits, TextLayout layout, String prefix,
                                          FeatureVector.Builder builder) {
        Map<String, List<Long>> dwells = new HashMap<>();
        Map<String, List<Long>> flights = new HashMap<>();
        for (List<NewInteractionEvent> events : visits) {
            collect(events, layout, TypingFeatureExtractor::rawKey, dwells, flights);
        }

        for (String c : layout.characters()) {
            builder.put(prefix + DWELL_PREFIX + token(c), mean(dwells.getOrDefault(c, List.of())));
        }
        for (String pair : layout.pairs()) {
            String[] ab = splitPair(pair);
            builder.put(prefix + FLIGHT_PREFIX + token(ab[0]) + "_" + token(ab[1]),
                    mean(flights.getOrDefault(pair, List.of())));
        }
    }

    /**
     * Aynı çift mantığı tuş kategorileriyle: {@code <prefix>flight_<A>_<B>}, ör. iban_flight_DIGIT_DIGIT.
     * Tuşun kendisinin kaydedilmediği alanlar için.
     */
    static void putCategoryPairFeatures(List<List<NewInteractionEvent>> visits, List<String[]> pairs, String prefix,
                                        FeatureVector.Builder builder) {
        SequencedSet<String> keys = new LinkedHashSet<>();
        pairs.forEach(ab -> keys.add(pairKey(ab[0], ab[1])));
        TextLayout layout = new TextLayout(new LinkedHashSet<>(), keys);
        Map<String, List<Long>> flights = new HashMap<>();
        for (List<NewInteractionEvent> events : visits) {
            collect(events, layout, TypingFeatureExtractor::categoryKey, new HashMap<>(), flights);
        }
        for (String pair : keys) {
            String[] ab = splitPair(pair);
            builder.put(prefix + FLIGHT_PREFIX + ab[0] + "_" + ab[1], mean(flights.getOrDefault(pair, List.of())));
        }
    }

    // Yazı tuşunun eşleştirme anahtarı: küçük harfli tuş. Yazı olmayan tuş ya da (ham tuş değil)
    // kategori değeri için null
    private static String rawKey(String value) {
        return KeyCategories.ALL.contains(value) || categoryKey(value) == null ? null : normalize(value);
    }

    // Yazı tuşunun kategorisi; yazı olmayan tuş için null
    private static String categoryKey(String value) {
        String category = KeyCategories.categoryOf(value);
        return TYPING_CATEGORIES.contains(category) ? category : null;
    }

    // Metnin farklı karakterleri ve farklı ardışık çiftleri (küçük harf), ilk görülme sırasıyla
    record TextLayout(SequencedSet<String> characters, SequencedSet<String> pairs) {
        static TextLayout of(String text) {
            List<String> chars = text.toLowerCase(TURKISH).codePoints().mapToObj(Character::toString).toList();
            SequencedSet<String> characters = new LinkedHashSet<>(chars);
            SequencedSet<String> pairs = new LinkedHashSet<>();
            for (int i = 1; i < chars.size(); i++) {
                pairs.add(pairKey(chars.get(i - 1), chars.get(i)));
            }
            return new TextLayout(characters, pairs);
        }
    }

    // Bir basış: tuş (küçük harf), basma zamanı ve eşleşen bırakma zamanı (yoksa null)
    private static final class Press {
        final String key;
        final long down;
        Long up;

        Press(String key, long down) {
            this.key = key;
            this.down = down;
        }
    }

    // keyOf: olay değeri → eşleştirme anahtarı (yazı olmayan tuş için null: çifti bozar)
    private static void collect(List<NewInteractionEvent> events, TextLayout layout, UnaryOperator<String> keyOf,
                                Map<String, List<Long>> dwells, Map<String, List<Long>> flights) {
        // Girdi dizisi: karakter basışları (Press) ve çifti bozan olaylar (null)
        List<Press> sequence = new ArrayList<>();
        Map<String, Deque<Press>> pending = new HashMap<>();

        for (NewInteractionEvent event : events) {
            if (event.eventType() == EventType.DELETION) {
                sequence.add(null);
            } else if (event.eventType() == EventType.KEYSTROKE) {
                if (KeyCategories.categoryOf(event.value()).equals(KeyCategories.MODIFIER)) {
                    continue;
                }
                String key = event.value() == null ? null : keyOf.apply(event.value());
                if (key == null) {
                    sequence.add(null);
                    continue;
                }
                Press press = new Press(key, event.timestamp());
                sequence.add(press);
                pending.computeIfAbsent(press.key, k -> new ArrayDeque<>()).addLast(press);
            } else if (event.eventType() == EventType.KEY_UP && event.value() != null) {
                Deque<Press> queue = pending.get(keyOf.apply(event.value()));
                if (queue != null && !queue.isEmpty()) {
                    queue.removeFirst().up = event.timestamp();
                }
            }
        }

        for (int i = 0; i < sequence.size(); i++) {
            Press p = sequence.get(i);
            if (p == null || p.up == null) {
                continue;
            }
            long dwell = p.up - p.down;
            if (layout.characters().contains(p.key) && dwell >= 0 && dwell <= MAX_DWELL_MS) {
                dwells.computeIfAbsent(p.key, k -> new ArrayList<>()).add(dwell);
            }
            Press q = i + 1 < sequence.size() ? sequence.get(i + 1) : null;
            if (q == null) {
                continue;
            }
            String pair = pairKey(p.key, q.key);
            long flight = q.down - p.up;
            if (layout.pairs().contains(pair) && flight >= -MAX_DWELL_MS && flight <= MAX_FLIGHT_MS) {
                flights.computeIfAbsent(pair, k -> new ArrayList<>()).add(flight);
            }
        }
    }

    static String normalize(String key) {
        return key.toLowerCase(TURKISH);
    }

    // İki karakteri tek anahtarda birleştirir; ayırıcı metinde geçemeyecek bir karakter
    private static String pairKey(String a, String b) {
        return a + '\u0000' + b;
    }

    private static String[] splitPair(String pair) {
        return pair.split("\u0000", 2);
    }

    /**
     * Özellik isminde kullanılan karakter karşılığı: harf/rakam olduğu gibi, boşluk SP, virgül COMMA,
     * nokta DOT, diğerleri U+XXXX. Böylece isimlerde boşluk, virgül veya tırnak olmaz (CSV / PostgreSQL
     * dizi dışa aktarımı sorunsuz) ve "_" ayırıcısı belirsizlik yaratmaz.
     */
    static String token(String c) {
        int cp = c.codePointAt(0);
        if (Character.isLetterOrDigit(cp)) {
            return c;
        }
        return switch (c) {
            case " " -> "SP";
            case "," -> "COMMA";
            case "." -> "DOT";
            default -> String.format("U+%04X", cp);
        };
    }
}
