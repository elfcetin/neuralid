package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.TurkishQKeyboard.DigraphClass;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SequencedSet;

import static neuralid.backend.service.extraction.KeyCategories.LETTER;
import static neuralid.backend.service.extraction.KeyCategories.SPACE;

/**
 * Tasarlanmış paragraf yazma testi (PARAGRAPH). Katılımcı ekrandaki {@link #TEXT} paragrafını tek bir
 * alana ({@link BankField#PARAGRAPH}) yazar. Metin sabit olduğu için alan hassas değildir: ham tuş kaydedilir.
 *
 * <p>Metin (analysis/paragraph, "3: balıkçı"; küçük harf, şapkasız) Türkçe Q klavyede uzak tuş geçişleri
 * sıradan metinden belirgin fazla olacak şekilde yazıldı: harf çiftlerinin %45'i uzak (sıradan Türkçede
 * ~%34); yakın, orta, uzak, aynı el, el değiştirme, aynı parmak ve Türkçe karakterli çiftlerin her biri
 * ≥ 15 (docs/PLAN.md, "Paragraf yazma testi"). Ayrıca {@link #DIGRAPHS}'taki sık çiftler her oturumda en az
 * {@link #MIN_OCCURRENCES} kez yazılır.
 *
 * <p>Özellikler ({@code para_} önekli; skora yalnızca bunlar girer, bkz. {@code ScaledManhattan.isScored}):
 * <ul>
 *   <li>{@link CodeEntryFeatureExtractor} özellikleri: dwell/flight ortalama ve sapma, toplam yazma süresi,
 *       duraksama (≥ 2 sn) ve düzeltme sayısı.</li>
 *   <li>{@code para_dwell_<c>}: metinde en az {@link #MIN_OCCURRENCES} kez geçen her harf ve boşluk için
 *       basılı tutma süresi ({@link #DWELL_CHARACTERS}); {@code para_turkishDwellMeanMs}: ç ğ ı ö ş ü.</li>
 *   <li>{@code para_flight_<a>_<b>}: {@link #DIGRAPHS}'taki her çift için geçiş süresi (KEY_UP → basış).</li>
 *   <li>{@code para_flight_LETTER_SPACE}, {@code para_flight_SPACE_LETTER}: kelime sonu ve başı.</li>
 *   <li>Klavye kategorileri ({@link TurkishQKeyboard}): yakın / orta / uzak, aynı el / el değiştirme, aynı
 *       parmak ve Türkçe karakterli çiftler için {@code para_digraph<Kategori>MeanMs} ve {@code …MedianMs}.
 *       Çiftin süresi basıştan basışa (DD): hızlı yazarken ikinci tuş birincisi bırakılmadan basılır
 *       (rollover), KEY_UP → basış negatif olur ve atılırdı; bu en çok el değiştirme çiftlerini eksik
 *       sayardı. Yalnızca araya başka basış (silme dahil) girmeyen iki harf; ≤ 2 sn.
 *       {@code para_farNearRatio}: uzak / yakın ortalaması.</li>
 *   <li>{@code para_errorsPer100}: 100 karakter basışında, basıldığı anda metindeki beklenen karakterle
 *       uyuşmayan basış. Beklenen konum yazılan metinden izlenir (karakter ekler, silme geri alır,
 *       {@link #RESET_MARKER} baştan başlatır).</li>
 *   <li>Yönlü harf çiftleri ({@link PairTimings}, {@link #TEXT_PAIRS}): dd/ud medyanı, normalize dd, oturum
 *       içi sapma ve örnek sayısı.</li>
 *   <li>Hizalamaya dayalı hata özellikleri ({@link #ERROR_FEATURES}, {@link TextEntryErrors}): yalnızca
 *       ölçülür, skora girmez.</li>
 *   <li>{@code para_pausesPer100}: 100 basışta, ardışık iki basış arası &gt; {@link #SHORT_PAUSE_MS} ms;
 *       {@code para_pauseTotalMs}: bu aralıkların toplamı (her biri {@link #MAX_PAUSE_MS} ile sınırlı).</li>
 * </ul>
 * "100'de" özellikleri sayım tabanını kullanır (MAD tabanı 1 = 100 karakterde bir olay; bkz.
 * {@link FeatureVector#COUNT_FEATURES}). Fare hızı/düzlüğü, pasteCount ve tabSwitchCount vektörde durur ama
 * skora girmez.
 *
 * <p>"Tekrar yaz" (doğruluk %80 altında, bir kez): istemci FOCUS {@link #RESET_MARKER} ve ardından yeniden
 * FOCUS {@code paragraph} gönderir. Süre özellikleri iki denemeyi de kapsar; hata oranı yazılan metni baştan
 * izler.
 *
 * <p><b>İngilizce sürüm</b> ({@link #TEXT_EN}, V14; hesabın içerik dili İngilizceyse): aynı özellikler, şu
 * farklarla: harf çiftleri {@link #DIGRAPHS_EN}, basılı tutma harfleri {@link #DWELL_CHARACTERS_EN}; klavye
 * kategorileri fiziksel tuştan ({@link PhysicalKeyboard}, {@code KeyboardEvent.code}) hesaplanır, böylece
 * metin hangi klavye düzeniyle yazılırsa yazılsın uzaklıklar doğrudur; Türkçe karakter kategorisi ve
 * {@code para_turkishDwellMeanMs} yoktur. Metin aynı kurallarla seçildi ({@code analysis/paragraph/en_keyboard.py}):
 * uzak geçiş %29 (sıradan İngilizcede ~%19), her kategoride ≥ 15 çift. Hangi sürüm olduğu oturumun görev
 * metninden ({@code task.content}) anlaşılır; profiller görev sürümüne bağlı olduğundan iki dil karışmaz.
 *
 * <p>Metin değişirse özellik adları değişir: eski PARAGRAPH profilleri kullanılmaz, profil yeni metnin
 * oturumlarından yeniden kurulur ({@code VerificationService}). Metnin veritabanındaki kopyası (task.content,
 * istemciye segment açılırken verilir) V10 migration'ındadır; ikisi aynı olmalı (testler denetler). Hata
 * oranı oturumun kendi görev metniyle ({@code task.content}) hesaplanır.
 */
@Component
public class ParagraphFeatureExtractor implements FeatureExtractor {

    public static final String TEXT = "sisli bir kış akşamı eski kalede ilk ışık yanar. "
            + "ahşap iskelede yaşlı bir balıkçı sessizce halat sarar, kedisi sıcak taşa yaslanıp uyuklar. "
            + "kale kapısında kelebek desenli eski bir kilim asılıdır. "
            + "şehirden gelen bir gezgin kadim surları keşfetmek isteyince dik yokuşu ağır ağır aşar. "
            + "gece ilerledikçe sahil derin bir sessizliğe bürünür.";

    // İngilizce sürüm (V14 task.content ile aynı; testler denetler)
    public static final String TEXT_EN = "a misty winter evening falls on the old castle and a small lamp is lit. "
            + "on a wooden pier an aging fisherman quietly unrolls his rope, and his cat sleeps soundly on a warm stone. "
            + "a patterned rug hangs above the castle gate. "
            + "a traveller from the capital walks slowly along the steep road to explore the ancient walls. "
            + "as the night unfolds the calm harbour sinks into a deep silence.";

    // Bir özelliğin her oturumda dayandığı en az örnek sayısı (metinde geçme sayısı)
    public static final int MIN_OCCURRENCES = 4;

    // Tasarlanan harf çiftleri (küçük harf); her biri metinde en az MIN_OCCURRENCES kez geçer
    public static final List<String> DIGRAPHS = List.of(
            "la", "ar", "le", "ka", "al", "ir", "bi", "es", "de", "şa", "li");

    // İngilizce metnin sık çiftleri; her biri en az MIN_OCCURRENCES kez
    public static final List<String> DIGRAPHS_EN = List.of(
            "he", "al", "th", "an", "is", "st", "in", "er", "on", "ca", "le");

    public static final String RESET_MARKER = "paragraph-reset";
    static final long SHORT_PAUSE_MS = 500;
    static final long MAX_PAUSE_MS = 10_000;

    public static final String TURKISH_DWELL_MEAN_MS = "turkishDwellMeanMs";
    public static final String FAR_NEAR_RATIO = "farNearRatio";
    public static final String ERRORS_PER_100 = "errorsPer100";
    public static final String PAUSES_PER_100 = "pausesPer100";
    public static final String PAUSE_TOTAL_MS = "pauseTotalMs";

    // Hizalamaya dayalı hata ölçümü (TextEntryErrors). Yalnızca ölçülür, skora girmez:
    // ScaledManhattan.MEASUREMENT_ONLY_FEATURES.
    public static final String ALIGNED_ERRORS_PER_100 = "alignedErrorsPer100";
    public static final String BACKSPACES_PER_100 = "backspacesPer100";
    public static final String CORRECTED_ERRORS_PER_100 = "correctedErrorsPer100";
    public static final String UNCORRECTED_ERRORS_PER_100 = "uncorrectedErrorsPer100";
    public static final String CONSECUTIVE_ERRORS_PER_100 = "consecutiveErrorsPer100";
    public static final String ERROR_NOTICE_MS = "errorNoticeMs";
    public static final String ERROR_FIX_MS = "errorFixMs";
    public static final String POST_ERROR_INTERVAL_MS = "postErrorIntervalMs";
    public static final String POST_ERROR_SLOWDOWN = "postErrorSlowdown";

    /**
     * Tek olaydan türeyebilen süreler için en az olay sayısı ("A", Parça C): fark etme/düzeltme süresi en az bu
     * kadar düzeltilmiş hatadan, hata sonrası ritim en az bu kadar hatalı basıştan; daha azında eksik (NaN).
     */
    public static final int MIN_ERROR_EVENTS = 3;

    public static final List<String> ERROR_FEATURES = List.of(ALIGNED_ERRORS_PER_100, BACKSPACES_PER_100,
            CORRECTED_ERRORS_PER_100, UNCORRECTED_ERRORS_PER_100, CONSECUTIVE_ERRORS_PER_100, ERROR_NOTICE_MS,
            ERROR_FIX_MS, POST_ERROR_INTERVAL_MS, POST_ERROR_SLOWDOWN);

    private static final Locale TURKISH = Locale.forLanguageTag("tr");
    private static final String PREFIX = BankField.PARAGRAPH.prefix();

    // Metinde en az MIN_OCCURRENCES kez geçen harfler ve boşluk, ilk görülme sırasıyla
    public static final SequencedSet<String> DWELL_CHARACTERS = frequentCharacters(TEXT, MIN_OCCURRENCES);
    public static final SequencedSet<String> DWELL_CHARACTERS_EN = frequentCharacters(TEXT_EN, MIN_OCCURRENCES);

    // Metinde en az PairTimings.MIN_TEXT_OCCURRENCES kez geçen yönlü harf çiftleri (Türkçe 17; algo-v2 Parça B).
    // İngilizce metnin çiftleri ayrı: özellik adları metne bağlı, profil görev sürümüne bağlı olduğu için diller karışmaz.
    public static final List<int[]> TEXT_PAIRS = PairTimings.textPairs(TEXT, PairTimings.MIN_TEXT_OCCURRENCES);
    public static final List<int[]> TEXT_PAIRS_EN = PairTimings.textPairs(TEXT_EN, PairTimings.MIN_TEXT_OCCURRENCES);

    private static final List<String[]> DIGRAPH_PAIRS = pairs(DIGRAPHS);
    private static final List<String[]> DIGRAPH_PAIRS_EN = pairs(DIGRAPHS_EN);

    private static final List<String[]> WORD_BOUNDARY = List.of(
            new String[]{LETTER, SPACE}, new String[]{SPACE, LETTER});

    private static List<String[]> pairs(List<String> digraphs) {
        return digraphs.stream()
                .map(d -> d.codePoints().mapToObj(Character::toString).toArray(String[]::new))
                .toList();
    }

    /** Oturumun görev metni İngilizce sürüm mü (yoksa Türkçe; boş içerik eski oturumlarda Türkçe sayılır) */
    public static boolean isEnglish(String taskContent) {
        return TEXT_EN.equals(taskContent);
    }

    public static String digraphMean(DigraphClass c) {
        return "digraph" + c.token() + "MeanMs";
    }

    public static String digraphMedian(DigraphClass c) {
        return "digraph" + c.token() + "MedianMs";
    }

    @Override
    public TaskType supportedTaskType() {
        return TaskType.PARAGRAPH;
    }

    @Override
    public FeatureVector extract(ExtractionContext context) {
        BankField field = BankField.PARAGRAPH;
        List<NewInteractionEvent> categorized = context.categorized();
        var categoryVisits = FieldEvents.split(categorized).visits(field);
        var rawVisits = FieldEvents.split(context.events()).visits(field);

        boolean english = isEnglish(context.taskContent());

        FeatureVector.Builder builder = FeatureVector.builder();
        CodeEntryFeatureExtractor.putFeatures(categoryVisits, field.prefix(), builder);
        TypingFeatureExtractor.putTextFeatures(rawVisits, english ? DWELL_CHARACTERS_EN : DWELL_CHARACTERS,
                english ? DIGRAPH_PAIRS_EN : DIGRAPH_PAIRS, field.prefix(), builder);
        TypingFeatureExtractor.putCategoryPairFeatures(categoryVisits, WORD_BOUNDARY, field.prefix(), builder);

        putKeyboardFeatures(rawVisits, english, builder);
        PairTimings.put(rawVisits, english ? TEXT_PAIRS_EN : TEXT_PAIRS, PREFIX, builder);
        String target = context.taskContent() == null || context.taskContent().isBlank() ? TEXT : context.taskContent();
        Typed typed = Typed.replay(context.events(), target);
        builder.put(PREFIX + ERRORS_PER_100, typed.characterKeys() == 0 ? 0.0
                : typed.wrongKeys() * 100.0 / typed.characterKeys());
        putErrorFeatures(TextEntryErrors.analyze(context.events(), target), builder);

        AbstractFeatureExtractor.putMouseFeatures(categorized, builder);
        return builder
                .put(SegmentFeatures.PASTE_COUNT, SegmentFeatures.pasteCount(categorized))
                .put(SegmentFeatures.TAB_SWITCH_COUNT, SegmentFeatures.tabSwitchCount(categorized))
                .build();
    }

    // Klavye kategorileri, Türkçe harf basılı tutma (yalnızca Türkçe), kısa duraksamalar (ham tuşlarla).
    // Türkçe: karakter Türkçe Q düzeninde; İngilizce: fiziksel tuş (PhysicalKeyboard), Türkçe kategorisi yok.
    private static void putKeyboardFeatures(List<List<NewInteractionEvent>> visits, boolean english,
                                            FeatureVector.Builder builder) {
        List<DigraphClass> classes = java.util.Arrays.stream(DigraphClass.values())
                .filter(c -> !english || c != DigraphClass.TURKISH)
                .toList();
        Map<DigraphClass, List<Long>> digraphs = new EnumMap<>(DigraphClass.class);
        for (DigraphClass c : classes) {
            digraphs.put(c, new ArrayList<>());
        }
        List<Long> turkishDwells = new ArrayList<>();
        long keyDowns = 0;
        long pauses = 0;
        long pauseTotal = 0;
        for (List<NewInteractionEvent> visit : visits) {
            turkishDwells.addAll(turkishDwellTimes(visit));
            List<NewInteractionEvent> downs = visit.stream().filter(AbstractFeatureExtractor::isKeyDown).toList();
            keyDowns += downs.size();
            for (int i = 1; i < downs.size(); i++) {
                NewInteractionEvent a = downs.get(i - 1);
                NewInteractionEvent b = downs.get(i);
                long gap = b.timestamp() - a.timestamp();
                if (gap > SHORT_PAUSE_MS) {
                    pauses++;
                    pauseTotal += Math.min(gap, MAX_PAUSE_MS);
                }
                if (isLetterKey(a, english) && isLetterKey(b, english) && gap >= 0
                        && gap <= AbstractFeatureExtractor.MAX_FLIGHT_MS) {
                    var found = english ? PhysicalKeyboard.classify(a, b) : TurkishQKeyboard.classify(a.value(), b.value());
                    for (DigraphClass c : found) {
                        digraphs.get(c).add(gap);
                    }
                }
            }
        }
        for (DigraphClass c : classes) {
            builder.put(PREFIX + digraphMean(c), AbstractFeatureExtractor.mean(digraphs.get(c)))
                    .put(PREFIX + digraphMedian(c), median(digraphs.get(c)));
        }
        double near = AbstractFeatureExtractor.mean(digraphs.get(DigraphClass.NEAR));
        double far = AbstractFeatureExtractor.mean(digraphs.get(DigraphClass.FAR));
        builder.put(PREFIX + FAR_NEAR_RATIO, near > 0 ? far / near : 0.0);
        if (!english) {
            builder.put(PREFIX + TURKISH_DWELL_MEAN_MS, AbstractFeatureExtractor.mean(turkishDwells));
        }
        builder.put(PREFIX + PAUSES_PER_100, keyDowns == 0 ? 0.0 : pauses * 100.0 / keyDowns)
                .put(PREFIX + PAUSE_TOTAL_MS, pauseTotal);
    }

    /**
     * Hizalamaya dayalı hata özellikleri ({@link TextEntryErrors}). Basış oranları 100 karakter basışında;
     * düzeltilmeyen hata 100 karakter son metinde. Süreler medyan (az örnek, uç değer), hata sonrası aralık
     * ortalama. {@code postErrorSlowdown}: hata sonrası aralık / tüm basış aralıklarının medyanı. Süre ve ritim
     * özelliklerinin örneği yoksa (hata ya da düzeltilen hata yok) değer eksiktir (NaN,
     * {@link FeatureVector#MAY_BE_MISSING}); oranlar her zaman tanımlıdır.
     */
    static void putErrorFeatures(TextEntryErrors.Result r, FeatureVector.Builder builder) {
        double perPress = r.characterKeys() == 0 ? 0.0 : 100.0 / r.characterKeys();
        double postError = r.errorKeys() < MIN_ERROR_EVENTS || r.postErrorIntervals().isEmpty() ? Double.NaN
                : AbstractFeatureExtractor.mean(r.postErrorIntervals());
        double typicalInterval = median(r.intervals());
        builder.put(PREFIX + ALIGNED_ERRORS_PER_100, r.errorKeys() * perPress)
                .put(PREFIX + BACKSPACES_PER_100, r.deletionKeys() * perPress)
                .put(PREFIX + CORRECTED_ERRORS_PER_100, r.correctedErrors() * perPress)
                .put(PREFIX + UNCORRECTED_ERRORS_PER_100,
                        r.finalLength() == 0 ? 0.0 : r.uncorrectedErrors() * 100.0 / r.finalLength())
                .put(PREFIX + CONSECUTIVE_ERRORS_PER_100, r.consecutiveErrors() * perPress)
                .put(PREFIX + ERROR_NOTICE_MS, r.noticeMs().size() < MIN_ERROR_EVENTS ? Double.NaN : median(r.noticeMs()))
                .put(PREFIX + ERROR_FIX_MS, r.fixMs().size() < MIN_ERROR_EVENTS ? Double.NaN : median(r.fixMs()))
                .put(PREFIX + POST_ERROR_INTERVAL_MS, postError)
                .put(PREFIX + POST_ERROR_SLOWDOWN,
                        Double.isNaN(postError) || typicalInterval <= 0 ? Double.NaN : postError / typicalInterval);
    }

    private static boolean isLetterKey(NewInteractionEvent e, boolean english) {
        return e.eventType() == EventType.KEYSTROKE
                && (english ? PhysicalKeyboard.isLetter(e) : TurkishQKeyboard.isLetter(e.value()));
    }

    // Türkçe harflerin basılı tutma süreleri: basış ve bırakış aynı harfle (büyük/küçük fark etmez) eşlenir
    static List<Long> turkishDwellTimes(List<NewInteractionEvent> visit) {
        List<Long> result = new ArrayList<>();
        Map<Integer, ArrayDeque<Long>> pending = new HashMap<>();
        for (NewInteractionEvent e : visit) {
            if (e.eventType() == EventType.KEYSTROKE && TurkishQKeyboard.isTurkishLetter(e.value())) {
                pending.computeIfAbsent(TurkishQKeyboard.normalize(e.value()), v -> new ArrayDeque<>())
                        .addLast(e.timestamp());
            } else if (e.eventType() == EventType.KEY_UP && TurkishQKeyboard.isTurkishLetter(e.value())) {
                Long down = pending.getOrDefault(TurkishQKeyboard.normalize(e.value()), new ArrayDeque<>()).pollFirst();
                if (down != null) {
                    long dwell = e.timestamp() - down;
                    if (dwell >= 0 && dwell <= AbstractFeatureExtractor.MAX_DWELL_MS) {
                        result.add(dwell);
                    }
                }
            }
        }
        return result;
    }

    static double median(List<Long> values) {
        if (values.isEmpty()) {
            return 0.0;
        }
        List<Long> sorted = values.stream().sorted().toList();
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
    }

    /**
     * Alana yazılan metnin olaylardan yeniden kurulması: karakter basışı ekler (beklenen karakterle
     * karşılaştırılır), silme son karakteri geri alır, {@link #RESET_MARKER} baştan başlatır.
     */
    record Typed(long characterKeys, long wrongKeys, String text) {

        static Typed replay(List<NewInteractionEvent> events, String target) {
            int[] expected = target.codePoints().toArray();
            List<Integer> typed = new ArrayList<>();
            long characters = 0;
            long wrong = 0;
            boolean inField = false;
            for (NewInteractionEvent e : events) {
                if (e.eventType() == EventType.FOCUS) {
                    if (RESET_MARKER.equals(e.value())) {
                        typed.clear();
                    } else if (!FieldEvents.isTabReturn(e)) {
                        inField = BankField.fromId(e.value()) == BankField.PARAGRAPH;
                    }
                    continue;
                }
                if (!inField) {
                    continue;
                }
                if (e.eventType() == EventType.KEYSTROKE && e.value() != null
                        && e.value().codePointCount(0, e.value().length()) == 1) {
                    int cp = e.value().codePointAt(0);
                    int position = typed.size();
                    characters++;
                    if (position >= expected.length || expected[position] != cp) {
                        wrong++;
                    }
                    typed.add(cp);
                } else if (AbstractFeatureExtractor.isDeletion(e) && !typed.isEmpty()) {
                    typed.removeLast();
                }
            }
            StringBuilder text = new StringBuilder();
            typed.forEach(text::appendCodePoint);
            return new Typed(characters, wrong, text.toString());
        }
    }

    // Küçük harfe çevrilmiş metinde en az min kez geçen harfler ve boşluk
    static SequencedSet<String> frequentCharacters(String text, int min) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        text.toLowerCase(TURKISH).codePoints()
                .filter(cp -> Character.isLetter(cp) || cp == ' ')
                .mapToObj(Character::toString)
                .forEach(c -> counts.merge(c, 1, Integer::sum));
        SequencedSet<String> result = new LinkedHashSet<>();
        counts.forEach((c, n) -> {
            if (n >= min) {
                result.add(c);
            }
        });
        return result;
    }

    // Küçük harfe çevrilmiş metinde ab çiftinin (iki kod noktası) kaç kez geçtiği
    static int occurrences(String text, String digraph) {
        List<String> chars = text.toLowerCase(TURKISH).codePoints().mapToObj(Character::toString).toList();
        List<String> pair = digraph.codePoints().mapToObj(Character::toString).toList();
        int n = 0;
        for (int i = 1; i < chars.size(); i++) {
            if (chars.get(i - 1).equals(pair.get(0)) && chars.get(i).equals(pair.get(1))) {
                n++;
            }
        }
        return n;
    }
}
