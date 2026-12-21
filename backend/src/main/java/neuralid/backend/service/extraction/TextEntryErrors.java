package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Sabit metin yazımında hizalamaya dayalı hata ölçümü (PARAGRAPH). {@link ParagraphFeatureExtractor.Typed}
 * basılan karakteri yazılan metindeki konumuyla karşılaştırır: tek bir eksik ya da fazla karakter sonrasındaki
 * her basışı kaydırır ve (silinene kadar) hepsini hatalı sayar. Burada her basış, yazılan metnin hedefin
 * başıyla en iyi hizalanmasına (Damerau–Levenshtein/OSA, önek uzaklığı) göre değerlendirilir:
 *
 * <p>{@code d(S) = min_j ED(S, hedef[0..j))}, yani yazılanın hedefin herhangi bir başına en küçük düzenleme
 * uzaklığı. Bir karakter basışı {@code d}'yi artırıyorsa hatalı basıştır; artırmıyorsa (hizalamada bir
 * hedef karakteriyle eşleşiyorsa) doğrudur. Eksik karakter ("kış" yerine "kş"), fazla karakter ve yanlış
 * karakter tek hata sayılır; sonraki doğru basışlar hizalamada yeniden eşleşir. Silme son karakteri ve
 * onun DP satırını geri alır.
 *
 * <p>Ölçülenler:
 * <ul>
 *   <li>Hatalı basış; daha sonra silinen hatalı basış (düzeltilen); son metnin önek uzaklığı
 *       (düzeltilmeyen); hemen önceki karakter basışı da hatalıyken (araya silme girmeden) yapılan hatalı basış
 *       (art arda hata); silme basışları.</li>
 *   <li>Fark etme süresi: hatalı basış → onu silen silme dizisinin ilk silmesi.
 *       Düzeltme süresi: o ilk silme → hata silindikten sonraki ilk doğru karakter basışı.</li>
 *   <li>Hata sonrası ritim: hatalı basıştan sonraki {@link #POST_ERROR_INTERVALS} basış aralığı (basıştan
 *       basışa, silme dahil; ≤ {@link AbstractFeatureExtractor#MAX_FLIGHT_MS}) ve tüm basış aralıklarının
 *       medyanı.</li>
 * </ul>
 *
 * <p>Olay kuralları {@code Typed} ile aynı: yalnızca paragraf alanındaki tek kod noktalı KEYSTROKE karakter,
 * DELETION son karakteri siler, {@link ParagraphFeatureExtractor#RESET_MARKER} metni baştan başlatır (önceki
 * denemenin hatalı basışları sayılır, düzeltilmiş sayılmaz), sekmeden dönüş metni sıfırlamaz. Büyük/küçük harf
 * ayrımı vardır (metin küçük harf). Sınır: istemci imleç hareketini ve seçip silmeyi kaydetmez; metnin
 * ortasında yapılan düzeltme sonda yapılmış gibi izlenir.
 */
public final class TextEntryErrors {

    static final int POST_ERROR_INTERVALS = 3;

    /**
     * @param noticeMs            düzeltilen her hata için fark etme süresi
     * @param fixMs               düzeltilen her hata için düzeltme süresi
     * @param postErrorIntervals  hatalı basışlardan sonraki basış aralıkları
     * @param intervals           tüm basış aralıkları (≤ MAX_FLIGHT_MS)
     */
    public record Result(long characterKeys, long deletionKeys, long errorKeys, long correctedErrors,
                         long uncorrectedErrors, long consecutiveErrors, int finalLength,
                         List<Long> noticeMs, List<Long> fixMs, List<Long> postErrorIntervals, List<Long> intervals) {
    }

    private TextEntryErrors() {
    }

    // Yazılan bir karakter: DP satırı (ED(yazılan, hedef[0..j)), j = 0..m), hatalı mı, basış zamanı
    private record Entry(int codePoint, int[] row, int distance, boolean error, long time) {
    }

    public static Result analyze(List<NewInteractionEvent> events, String target) {
        int[] expected = target.codePoints().toArray();
        int[] base = new int[expected.length + 1];
        for (int j = 0; j <= expected.length; j++) {
            base[j] = j;
        }

        List<Entry> stack = new ArrayList<>();
        long characters = 0;
        long deletions = 0;
        long errors = 0;
        long corrected = 0;
        long consecutive = 0;
        List<Long> notice = new ArrayList<>();
        List<Long> fix = new ArrayList<>();
        List<Long> postError = new ArrayList<>();
        List<Long> intervals = new ArrayList<>();

        boolean inField = false;
        boolean previousWasError = false;
        Long deletionRunStart = null;      // içinde bulunulan silme dizisinin ilk silmesi
        List<Long> pendingFixes = new ArrayList<>(); // silinmiş hataların silme dizisi başlangıçları
        Long lastKeyDown = null;
        int postErrorRemaining = 0;

        for (NewInteractionEvent e : events) {
            if (e.eventType() == EventType.FOCUS) {
                if (ParagraphFeatureExtractor.RESET_MARKER.equals(e.value())) {
                    stack.clear();
                    pendingFixes.clear();
                    previousWasError = false;
                    deletionRunStart = null;
                    postErrorRemaining = 0;
                    lastKeyDown = null;
                } else if (!FieldEvents.isTabReturn(e)) {
                    inField = BankField.fromId(e.value()) == BankField.PARAGRAPH;
                }
                continue;
            }
            if (!inField) {
                continue;
            }
            boolean character = e.eventType() == EventType.KEYSTROKE && e.value() != null
                    && e.value().codePointCount(0, e.value().length()) == 1;
            boolean deletion = AbstractFeatureExtractor.isDeletion(e);
            if (!character && !deletion) {
                continue;
            }

            long now = e.timestamp();
            if (lastKeyDown != null) {
                long gap = now - lastKeyDown;
                if (gap >= 0 && gap <= AbstractFeatureExtractor.MAX_FLIGHT_MS) {
                    intervals.add(gap);
                    if (postErrorRemaining > 0) {
                        postError.add(gap);
                    }
                }
                if (postErrorRemaining > 0) {
                    postErrorRemaining--;
                }
            }
            lastKeyDown = now;

            if (character) {
                characters++;
                deletionRunStart = null;
                int cp = e.value().codePointAt(0);
                Entry top = stack.isEmpty() ? null : stack.getLast();
                int[] previousRow = top == null ? base : top.row();
                int[] beforePrevious = stack.size() < 2 ? (top == null ? null : base) : stack.get(stack.size() - 2).row();
                int previousDistance = top == null ? 0 : top.distance();
                int[] row = step(beforePrevious, top == null ? -1 : top.codePoint(), previousRow, expected, cp);
                int distance = min(row);
                boolean error = distance > previousDistance;
                stack.add(new Entry(cp, row, distance, error, now));
                if (error) {
                    errors++;
                    if (previousWasError) {
                        consecutive++;
                    }
                    postErrorRemaining = POST_ERROR_INTERVALS;
                } else {
                    for (long start : pendingFixes) {
                        fix.add(now - start);
                    }
                    pendingFixes.clear();
                }
                previousWasError = error;
            } else {
                deletions++;
                previousWasError = false;
                if (deletionRunStart == null) {
                    deletionRunStart = now;
                }
                if (!stack.isEmpty()) {
                    Entry removed = stack.removeLast();
                    if (removed.error()) {
                        corrected++;
                        notice.add(deletionRunStart - removed.time());
                        pendingFixes.add(deletionRunStart);
                    }
                }
            }
        }

        long uncorrected = stack.isEmpty() ? 0 : stack.getLast().distance();
        return new Result(characters, deletions, errors, corrected, uncorrected, consecutive, stack.size(),
                notice, fix, postError, intervals);
    }

    /**
     * Damerau–Levenshtein (OSA) DP'nin bir sonraki satırı: önceki satır ED(S, hedef[0..j)), yeni satır
     * ED(S + c, hedef[0..j)). Yer değiştirmiş iki komşu karakter ("kşı" ↔ "kış") tek hata sayılır.
     *
     * @param beforePrevious S'nin son karakteri olmadan satır (S boşsa null)
     * @param last           S'nin son karakteri (S boşsa -1)
     */
    static int[] step(int[] beforePrevious, int last, int[] previous, int[] expected, int c) {
        int[] row = new int[previous.length];
        row[0] = previous[0] + 1;
        for (int j = 1; j < row.length; j++) {
            int substitute = previous[j - 1] + (expected[j - 1] == c ? 0 : 1);
            int insert = previous[j] + 1;   // c fazladan yazıldı
            int skip = row[j - 1] + 1;      // hedef[j-1] atlandı
            row[j] = Math.min(substitute, Math.min(insert, skip));
            if (beforePrevious != null && j >= 2 && c == expected[j - 2] && last == expected[j - 1]) {
                row[j] = Math.min(row[j], beforePrevious[j - 2] + 1);
            }
        }
        return row;
    }

    private static int min(int[] row) {
        int m = Integer.MAX_VALUE;
        for (int v : row) {
            m = Math.min(m, v);
        }
        return m;
    }
}
