package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stroop testi (STROOP). Ekranda bir renk adı (KIRMIZI, YEŞİL, MAVİ, SARI) başka ya da aynı renkte yazılır;
 * katılımcı yazının <em>rengine</em> göre bir tuşa basar (D kırmızı, F yeşil, J mavi, K sarı). Önce
 * alıştırma (aşama P, geri bildirimli), sonra asıl denemeler (aşama T). Dizi herkes için aynı (frontend
 * bank/tests/stroop/stroop.js); sunucu olayların değerinden okur, diziye bağlı değildir.
 *
 * <p>Olaylar (frontend kendi kaydını tutar, fare testleri gibi): STROOP_STIMULUS "aşama:deneme:kelime:renk",
 * STROOP_RESPONSE "aşama:deneme:cevap:doğru", STROOP_TIMEOUT "aşama:deneme", tuşlar KEYSTROKE / KEY_UP
 * (değer KeyboardEvent.code). Tepki süresi = cevabın zamanı − uyaranın zamanı.
 *
 * <p>Özellikler ({@code strp_} önekli, yalnızca asıl denemeler; skora yalnızca bunlar girer). Süreler doğru
 * cevaplardan, {@link #ANTICIPATION_MS}'den kısa olanlar (uyaranı görmeden basma) hariç:
 * <ul>
 *   <li>{@code strp_rtCongruentMeanMs}, {@code strp_rtIncongruentMeanMs}, {@code strp_interferenceMs}
 *       (uyumsuz − uyumlu: Stroop etkisi), {@code strp_rtMedianMs}, {@code strp_rtCv};</li>
 *   <li>{@code strp_postErrorSlowingMs}: yanlıştan sonraki doğru cevabın süresi − doğrudan sonrakilerin
 *       ortalaması;</li>
 *   <li>{@code strp_fatigueMs}: ikinci yarının ortalaması − ilk yarının;</li>
 *   <li>{@code strp_holdMedianMs}: cevap tuşunun basılı kalma süresi;</li>
 *   <li>{@code strp_errorsPer100}, {@code strp_timeoutCount}, {@code strp_anticipationCount}.</li>
 * </ul>
 */
@Component
public class StroopFeatureExtractor implements FeatureExtractor {

    public static final String PREFIX = "strp_";
    // Bundan kısa tepki uyaranı görmeden basılmış sayılır
    public static final long ANTICIPATION_MS = 150;

    public static final String RT_CONGRUENT_MEAN_MS = PREFIX + "rtCongruentMeanMs";
    public static final String RT_INCONGRUENT_MEAN_MS = PREFIX + "rtIncongruentMeanMs";
    public static final String INTERFERENCE_MS = PREFIX + "interferenceMs";
    public static final String RT_MEDIAN_MS = PREFIX + "rtMedianMs";
    public static final String RT_CV = PREFIX + "rtCv";
    public static final String POST_ERROR_SLOWING_MS = PREFIX + "postErrorSlowingMs";
    public static final String FATIGUE_MS = PREFIX + "fatigueMs";
    public static final String HOLD_MEDIAN_MS = PREFIX + "holdMedianMs";
    public static final String ERRORS_PER_100 = PREFIX + "errorsPer100";
    public static final String TIMEOUT_COUNT = PREFIX + "timeoutCount";
    public static final String ANTICIPATION_COUNT = PREFIX + "anticipationCount";

    static final String TEST_PHASE = "T";

    /**
     * Bir asıl deneme. rt: tepki süresi (ms), cevap yoksa (süre doldu) null; correct: cevap doğru mu;
     * hold: cevap tuşunun basılı kalma süresi, bilinmiyorsa null.
     */
    record Trial(int index, boolean congruent, Long rt, boolean correct, boolean timedOut, Long hold) {

        boolean usable() {
            return rt != null && correct && rt >= ANTICIPATION_MS;
        }
    }

    @Override
    public TaskType supportedTaskType() {
        return TaskType.STROOP;
    }

    @Override
    public FeatureVector extract(ExtractionContext context) {
        List<Trial> trials = trials(context.events());
        List<Long> congruent = new ArrayList<>();
        List<Long> incongruent = new ArrayList<>();
        List<Long> all = new ArrayList<>();
        for (Trial t : trials) {
            if (t.usable()) {
                (t.congruent() ? congruent : incongruent).add(t.rt());
                all.add(t.rt());
            }
        }
        long answered = trials.stream().filter(t -> t.rt() != null).count();
        long errors = trials.stream().filter(t -> t.rt() != null && !t.correct()).count();
        long anticipations = trials.stream().filter(t -> t.rt() != null && t.rt() < ANTICIPATION_MS).count();
        long timeouts = trials.stream().filter(Trial::timedOut).count();

        double congruentMean = mean(congruent);
        double incongruentMean = mean(incongruent);
        return FeatureVector.builder()
                .put(RT_CONGRUENT_MEAN_MS, congruentMean)
                .put(RT_INCONGRUENT_MEAN_MS, incongruentMean)
                .put(INTERFERENCE_MS, congruent.isEmpty() || incongruent.isEmpty() ? 0 : incongruentMean - congruentMean)
                .put(RT_MEDIAN_MS, MouseTrack.median(all))
                .put(RT_CV, cv(all))
                .put(POST_ERROR_SLOWING_MS, postErrorSlowing(trials))
                .put(FATIGUE_MS, fatigue(trials))
                .put(HOLD_MEDIAN_MS, MouseTrack.median(trials.stream().filter(t -> t.hold() != null)
                        .map(Trial::hold).toList()))
                .put(ERRORS_PER_100, answered == 0 ? 0 : errors * 100.0 / answered)
                .put(TIMEOUT_COUNT, timeouts)
                .put(ANTICIPATION_COUNT, anticipations)
                .build();
    }

    /** Asıl denemeler, sırayla. Uyaranı olmayan cevap ve bozuk değerler atlanır. */
    static List<Trial> trials(List<NewInteractionEvent> events) {
        record Shown(long at, boolean congruent) {
        }
        Map<Integer, Shown> shown = new HashMap<>();
        Map<Integer, Trial> result = new LinkedHashMap<>();
        Map<String, Long> downAt = new HashMap<>();       // tuş → son basış zamanı
        Map<Integer, String> responseKey = new HashMap<>(); // deneme → cevabı veren tuş
        String lastKey = null;
        Integer awaitingUp = null;                         // basılı kalma süresi beklenen deneme

        for (NewInteractionEvent e : events) {
            switch (e.eventType()) {
                case KEYSTROKE -> {
                    if (e.value() != null) {
                        downAt.put(e.value(), e.timestamp());
                        lastKey = e.value();
                    }
                }
                case KEY_UP -> {
                    if (awaitingUp != null && e.value() != null && e.value().equals(responseKey.get(awaitingUp))
                            && downAt.containsKey(e.value())) {
                        Trial t = result.get(awaitingUp);
                        long hold = e.timestamp() - downAt.get(e.value());
                        result.put(awaitingUp, new Trial(t.index(), t.congruent(), t.rt(), t.correct(), t.timedOut(),
                                hold >= 0 ? hold : null));
                        awaitingUp = null;
                    }
                }
                case STROOP_STIMULUS -> {
                    String[] p = parts(e.value(), 4);
                    Integer index = p == null || !TEST_PHASE.equals(p[0]) ? null : parseInt(p[1]);
                    if (index != null) {
                        shown.put(index, new Shown(e.timestamp(), p[2].equals(p[3])));
                    }
                }
                case STROOP_RESPONSE -> {
                    String[] p = parts(e.value(), 4);
                    Integer index = p == null || !TEST_PHASE.equals(p[0]) ? null : parseInt(p[1]);
                    Shown s = index == null ? null : shown.get(index);
                    if (s != null && !result.containsKey(index)) {
                        result.put(index, new Trial(index, s.congruent(), e.timestamp() - s.at(), "1".equals(p[3]),
                                false, null));
                        responseKey.put(index, lastKey);
                        awaitingUp = index;
                    }
                }
                case STROOP_TIMEOUT -> {
                    String[] p = parts(e.value(), 2);
                    Integer index = p == null || !TEST_PHASE.equals(p[0]) ? null : parseInt(p[1]);
                    Shown s = index == null ? null : shown.get(index);
                    if (s != null && !result.containsKey(index)) {
                        result.put(index, new Trial(index, s.congruent(), null, false, true, null));
                    }
                }
                default -> {
                    // diğer olaylar denemeyi etkilemez
                }
            }
        }
        return List.copyOf(result.values());
    }

    // Yanlış cevaptan sonraki doğru cevabın süresi − doğru cevaptan sonraki doğru cevapların ortalaması
    static double postErrorSlowing(List<Trial> trials) {
        List<Long> afterError = new ArrayList<>();
        List<Long> afterCorrect = new ArrayList<>();
        for (int i = 1; i < trials.size(); i++) {
            Trial prev = trials.get(i - 1);
            Trial t = trials.get(i);
            if (!t.usable() || prev.rt() == null) {
                continue;
            }
            (prev.correct() ? afterCorrect : afterError).add(t.rt());
        }
        return afterError.isEmpty() || afterCorrect.isEmpty() ? 0 : mean(afterError) - mean(afterCorrect);
    }

    // İkinci yarının ortalaması − ilk yarının (yorulma ya da alışma)
    static double fatigue(List<Trial> trials) {
        int half = trials.size() / 2;
        List<Long> first = trials.subList(0, half).stream().filter(Trial::usable).map(Trial::rt).toList();
        List<Long> second = trials.subList(half, trials.size()).stream().filter(Trial::usable).map(Trial::rt).toList();
        return first.isEmpty() || second.isEmpty() ? 0 : mean(second) - mean(first);
    }

    private static String[] parts(String value, int count) {
        if (value == null) {
            return null;
        }
        String[] p = value.split(":", -1);
        return p.length < count ? null : p;
    }

    private static Integer parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static double mean(List<Long> values) {
        return values.isEmpty() ? 0 : values.stream().mapToLong(Long::longValue).average().orElse(0);
    }

    private static double cv(List<Long> values) {
        if (values.size() < 2) {
            return 0;
        }
        double m = mean(values);
        double var = values.stream().mapToDouble(v -> (v - m) * (v - m)).sum() / values.size();
        return m == 0 ? 0 : Math.sqrt(var) / m;
    }
}
