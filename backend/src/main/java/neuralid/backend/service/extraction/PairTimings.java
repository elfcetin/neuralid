package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedSet;

/**
 * Paragraf metnindeki yönlü harf çiftlerinin (a→b ile b→a ayrı) geçiş süreleri (algo-v2, Parça B).
 *
 * <p>Çiftler: metinde (Türkçe küçük harfle) art arda gelen iki harf, en az {@link #MIN_TEXT_OCCURRENCES} kez
 * geçenler ({@link #textPairs}). Metin "balıkçı"da 17 çift.
 *
 * <p>Oturumda her çift için, araya başka basış (silme, boşluk, noktalama dahil) girmeden basılan iki harften:
 * <ul>
 *   <li>{@code dd_<a>_<b>}: basıştan basışa (down-to-down) süre medyanı, [0, 2000] ms;</li>
 *   <li>{@code ud_<a>_<b>}: a'nın bırakılmasından b'nin basılmasına (up-to-down) süre medyanı,
 *       [−1000, 2000] ms (hızlı yazımda b, a bırakılmadan basılınca negatif);</li>
 *   <li>{@code ddn_<a>_<b>}: dd medyanı / oturumdaki bütün harf→harf geçişlerinin dd medyanı (genel yazma
 *       hızına göre normalize; 1 = kişinin olağan geçişi);</li>
 *   <li>{@code ddMad_<a>_<b>}: çiftin dd örneklerinin medyana göre ortalama mutlak sapması (oturum içi);</li>
 *   <li>{@code ddCount_<a>_<b>}: geçerli dd örneği sayısı.</li>
 * </ul>
 * Geçerli örnek {@link #MIN_SESSION_SAMPLES}'tan azsa dd, ddn, ddMad eksiktir (NaN); ud kendi örnek sayısına
 * göre. Tuşlar Türkçe küçültmeyle eşlenir (I → ı, İ → i; Shift önce bırakılsa da "Ş" basılıp "ş" bırakılır);
 * değiştirici tuşlar yok sayılır. Her basış, sonraki henüz eşleşmemiş ilk aynı tuşlu KEY_UP ile eşleşir.
 */
public final class PairTimings {

    public static final int MIN_TEXT_OCCURRENCES = 4;
    public static final int MIN_SESSION_SAMPLES = 3;

    public static final String DD_PREFIX = "dd_";
    public static final String UD_PREFIX = "ud_";
    public static final String DDN_PREFIX = "ddn_";
    public static final String DD_MAD_PREFIX = "ddMad_";
    public static final String DD_COUNT_PREFIX = "ddCount_";

    static final long MAX_DD_MS = AbstractFeatureExtractor.MAX_FLIGHT_MS;
    static final long MIN_UD_MS = -AbstractFeatureExtractor.MAX_DWELL_MS;

    private PairTimings() {
    }

    /** Metinde en az {@code min} kez art arda geçen harf çiftleri ({a, b}, kod noktası), ilk görülme sırasıyla. */
    public static List<int[]> textPairs(String text, int min) {
        Map<Long, Integer> counts = new LinkedHashMap<>();
        int[] cps = text.codePoints().map(cp -> TurkishQKeyboard.normalize(Character.toString(cp))).toArray();
        for (int i = 1; i < cps.length; i++) {
            if (isLetter(cps[i - 1]) && isLetter(cps[i])) {
                counts.merge(key(cps[i - 1], cps[i]), 1, Integer::sum);
            }
        }
        List<int[]> pairs = new ArrayList<>();
        counts.forEach((k, n) -> {
            if (n >= min) {
                pairs.add(new int[]{(int) (k >> 32), (int) (long) k});
            }
        });
        return pairs;
    }

    public static String name(String prefix, int[] pair) {
        return prefix + Character.toString(pair[0]) + "_" + Character.toString(pair[1]);
    }

    /** Özellikleri {@code fieldPrefix} (ör. "para_") ile ekler; olaylar ham tuşlu, liste başına bir alan ziyareti. */
    static void put(List<List<NewInteractionEvent>> visits, List<int[]> pairs, String fieldPrefix,
                    FeatureVector.Builder builder) {
        Map<Long, List<Long>> dd = new HashMap<>();
        Map<Long, List<Long>> ud = new HashMap<>();
        List<Long> allDd = new ArrayList<>();
        for (List<NewInteractionEvent> visit : visits) {
            collect(visit, dd, ud, allDd);
        }
        double typical = median(allDd);
        for (int[] pair : pairs) {
            long k = key(pair[0], pair[1]);
            List<Long> d = dd.getOrDefault(k, List.of());
            List<Long> u = ud.getOrDefault(k, List.of());
            boolean enough = d.size() >= MIN_SESSION_SAMPLES;
            double ddMedian = enough ? median(d) : Double.NaN;
            builder.put(fieldPrefix + name(DD_PREFIX, pair), ddMedian)
                    .put(fieldPrefix + name(UD_PREFIX, pair), u.size() >= MIN_SESSION_SAMPLES ? median(u) : Double.NaN)
                    .put(fieldPrefix + name(DDN_PREFIX, pair), enough && typical > 0 ? ddMedian / typical : Double.NaN)
                    .put(fieldPrefix + name(DD_MAD_PREFIX, pair), enough ? mad(d, ddMedian) : Double.NaN)
                    .put(fieldPrefix + name(DD_COUNT_PREFIX, pair), d.size());
        }
    }

    // Bir basış: harf (Türkçe küçük; harf değilse -1, çifti böler), basma ve eşleşen bırakma zamanı
    private static final class Press {
        final int letter;
        final String key;
        final long down;
        Long up;

        Press(int letter, String key, long down) {
            this.letter = letter;
            this.key = key;
            this.down = down;
        }
    }

    private static void collect(List<NewInteractionEvent> events, Map<Long, List<Long>> dd,
                                Map<Long, List<Long>> ud, List<Long> allDd) {
        List<Press> presses = new ArrayList<>();
        Map<String, Deque<Press>> pending = new HashMap<>();
        for (NewInteractionEvent e : events) {
            if (e.eventType() == EventType.DELETION) {
                presses.add(new Press(-1, null, e.timestamp()));
            } else if (e.eventType() == EventType.KEYSTROKE && e.value() != null) {
                if (KeyCategories.MODIFIER.equals(KeyCategories.categoryOf(e.value()))) {
                    continue;
                }
                Integer cp = TurkishQKeyboard.normalize(e.value());
                String key = cp == null ? e.value() : Character.toString(cp);
                Press p = new Press(cp != null && isLetter(cp) ? cp : -1, key, e.timestamp());
                presses.add(p);
                pending.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(p);
            } else if (e.eventType() == EventType.KEY_UP && e.value() != null) {
                Integer cp = TurkishQKeyboard.normalize(e.value());
                Deque<Press> queue = pending.get(cp == null ? e.value() : Character.toString(cp));
                if (queue != null && !queue.isEmpty()) {
                    queue.removeFirst().up = e.timestamp();
                }
            }
        }
        for (int i = 1; i < presses.size(); i++) {
            Press a = presses.get(i - 1);
            Press b = presses.get(i);
            if (a.letter < 0 || b.letter < 0) {
                continue;
            }
            long k = key(a.letter, b.letter);
            long d = b.down - a.down;
            if (d >= 0 && d <= MAX_DD_MS) {
                dd.computeIfAbsent(k, x -> new ArrayList<>()).add(d);
                allDd.add(d);
            }
            if (a.up != null) {
                long u = b.down - a.up;
                if (u >= MIN_UD_MS && u <= MAX_DD_MS) {
                    ud.computeIfAbsent(k, x -> new ArrayList<>()).add(u);
                }
            }
        }
    }

    private static boolean isLetter(int cp) {
        return TurkishQKeyboard.isLetter(Character.toString(cp));
    }

    private static long key(int a, int b) {
        return ((long) a << 32) | (b & 0xffffffffL);
    }

    static double median(List<Long> values) {
        return ParagraphFeatureExtractor.median(values);
    }

    // Medyana göre ortalama mutlak sapma
    static double mad(List<Long> values, double center) {
        return values.stream().mapToDouble(v -> Math.abs(v - center)).average().orElse(Double.NaN);
    }

    // Belgeleme ve testler için: çift adlarının sırası
    static SequencedSet<String> names(List<int[]> pairs) {
        SequencedSet<String> names = new LinkedHashSet<>();
        pairs.forEach(p -> names.add(Character.toString(p[0]) + Character.toString(p[1])));
        return names;
    }
}
