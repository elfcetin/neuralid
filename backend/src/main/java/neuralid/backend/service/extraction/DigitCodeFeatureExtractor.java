package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedSet;

/**
 * Kod girişi testi (DIGIT_CODE). Katılımcı ekranda sırayla görünen altı haneli {@link #CODES}'u tek bir alana
 * ({@link BankField#CODE}) yazıp her birini Enter ile gönderir. Kodlar sabit ve herkes için aynı olduğu için
 * alan hassas değildir: tuşun kendisi kaydedilir.
 *
 * <p>Dört kod (V13; V12'de altıydı), sabit tohumla (20261220) seçildi: her rakam en az iki kez geçer, rakam
 * satırında yakın (komşu) 6, orta (2–3 tuş) 5, uzak (≥ 4 tuş) 7 geçiş ve 2 tekrar (aynı rakam art arda).
 *
 * <p>Sayı tuş takımı kapalıdır: tarayıcı Numpad tuşlarını engeller (alana rakam girmez). Bu basışlar
 * {@code keyCode} ile kaydedilir ama burada yok sayılır ({@link #withoutNumpad}); keyCode'u olmayan eski
 * olaylar olduğu gibi kalır. Yanlış gönderilen kod temizlenip yeniden istenir; üç yanlıştan sonra sıradakine geçilir
 * (frontend bank/tests/code/DigitCodeTest.jsx, {@link #MAX_ATTEMPTS}). Sunucu aynı kuralla olaylardan yeniden
 * kurar.
 *
 * <p>Özellikler ({@code code_} önekli; skora yalnızca bunlar girer, LOGIN ve PARAGRAPH gibi):
 * <ul>
 *   <li>{@link CodeEntryFeatureExtractor}: basılı tutma ve geçiş ortalaması/sapması, toplam yazma süresi,
 *       duraksama ve düzeltme sayısı;</li>
 *   <li>{@code code_dwell_<rakam>}: her rakamın basılı tutma süresi;</li>
 *   <li>{@code code_digraph{Near,Mid,Far,Repeat}Ms}: kod içinde ardışık iki rakamın basışları arası
 *       (down-to-down), rakam satırındaki uzaklığa göre; Backspace ve Enter çifti böler;</li>
 *   <li>{@code code_enterLatencyMs}: son rakamdan Enter'a, {@code code_interCodeMs}: Enter'dan sıradaki kodun
 *       ilk rakamına, {@code code_codeTimeMs}: ilk rakamdan Enter'a (ortalama);</li>
 *   <li>{@code code_wrongCodeCount}: yanlış gönderilen kod sayısı.</li>
 * </ul>
 * Fare özellikleri, pasteCount ve tabSwitchCount vektörde durur ama skora girmez.
 *
 * <p>Kodlar değişirse özelliklerin dağılımı değişir: yeni bir task satırı açılmalı (paragraf metni gibi).
 * Kodların veritabanındaki kopyası (task.content, istemciye segment açılırken verilir) V13 migration'ında;
 * ikisi aynı olmalı (DigitCodeFeatureExtractorTest denetler).
 */
@Component
public class DigitCodeFeatureExtractor implements FeatureExtractor {

    public static final String PREFIX = BankField.CODE.prefix();

    public static final List<String> CODES = List.of("909235", "018335", "486254", "126774");
    // task.content biçimi: boşlukla ayrılmış kodlar
    public static final String CONTENT = String.join(" ", CODES);
    public static final int CODE_LENGTH = 6;
    // Bir kod için en çok bu kadar gönderim; sonra sıradaki koda geçilir
    public static final int MAX_ATTEMPTS = 3;

    public static final String DIGRAPH_NEAR_MS = "digraphNearMs";
    public static final String DIGRAPH_MID_MS = "digraphMidMs";
    public static final String DIGRAPH_FAR_MS = "digraphFarMs";
    public static final String DIGRAPH_REPEAT_MS = "digraphRepeatMs";
    public static final String ENTER_LATENCY_MS = "enterLatencyMs";
    public static final String INTER_CODE_MS = "interCodeMs";
    public static final String CODE_TIME_MS = "codeTimeMs";
    public static final String WRONG_CODE_COUNT = "wrongCodeCount";

    // Rakam satırındaki sıra: 1 2 3 4 5 6 7 8 9 0
    private static final String ROW = "1234567890";

    enum Distance { REPEAT, NEAR, MID, FAR }

    static final SequencedSet<String> DIGITS = new LinkedHashSet<>(Arrays.asList("0123456789".split("")));

    @Override
    public TaskType supportedTaskType() {
        return TaskType.DIGIT_CODE;
    }

    @Override
    public FeatureVector extract(ExtractionContext original) {
        ExtractionContext context = withoutNumpad(original);
        BankField field = BankField.CODE;
        List<NewInteractionEvent> categorized = context.categorized();
        var categoryVisits = FieldEvents.split(categorized).visits(field);
        var rawVisits = FieldEvents.split(context.events()).visits(field);

        FeatureVector.Builder builder = FeatureVector.builder();
        CodeEntryFeatureExtractor.putFeatures(categoryVisits, PREFIX, builder);
        TypingFeatureExtractor.putTextFeatures(rawVisits, DIGITS, List.of(), PREFIX, builder);

        List<NewInteractionEvent> raw = rawVisits.stream().flatMap(List::stream).toList();
        Map<Distance, List<Long>> digraphs = digraphs(raw);
        builder.put(PREFIX + DIGRAPH_NEAR_MS, mean(digraphs.get(Distance.NEAR)))
                .put(PREFIX + DIGRAPH_MID_MS, mean(digraphs.get(Distance.MID)))
                .put(PREFIX + DIGRAPH_FAR_MS, mean(digraphs.get(Distance.FAR)))
                .put(PREFIX + DIGRAPH_REPEAT_MS, mean(digraphs.get(Distance.REPEAT)));

        Entry entry = Entry.replay(raw, codes(context.taskContent()));
        builder.put(PREFIX + ENTER_LATENCY_MS, mean(entry.enterLatencies()))
                .put(PREFIX + INTER_CODE_MS, mean(entry.interCode()))
                .put(PREFIX + CODE_TIME_MS, mean(entry.codeTimes()))
                .put(PREFIX + WRONG_CODE_COUNT, entry.wrong());

        AbstractFeatureExtractor.putMouseFeatures(categorized, builder);
        return builder
                .put(SegmentFeatures.PASTE_COUNT, SegmentFeatures.pasteCount(categorized))
                .put(SegmentFeatures.TAB_SWITCH_COUNT, SegmentFeatures.tabSwitchCount(categorized))
                .build();
    }

    // Tarayıcının engellediği sayı tuş takımı basışları (keyCode "Numpad…") çıkarılmış olaylar: alana rakam
    // girmedikleri için ne yazımın yeniden kurulmasına ne de süre özelliklerine girerler
    static ExtractionContext withoutNumpad(ExtractionContext context) {
        List<NewInteractionEvent> kept = context.events().stream().filter(e -> !isNumpad(e)).toList();
        if (kept.size() == context.events().size()) {
            return context;
        }
        return new ExtractionContext(context.sessionId(), context.taskType(), context.startedAtMs(),
                context.submittedAtMs(), kept, context.taskContent());
    }

    static boolean isNumpad(NewInteractionEvent e) {
        return e.keyCode() != null && e.keyCode().startsWith("Numpad");
    }

    // task.content'teki kodlar; boşsa ya da biçimi bozuksa koddakiler
    static List<String> codes(String content) {
        if (content == null || content.isBlank()) {
            return CODES;
        }
        List<String> parsed = Arrays.stream(content.trim().split("\\s+")).toList();
        boolean valid = parsed.stream().allMatch(c -> c.length() == CODE_LENGTH && c.chars().allMatch(Character::isDigit));
        return valid ? parsed : CODES;
    }

    static Distance distance(String a, String b) {
        int d = Math.abs(ROW.indexOf(a) - ROW.indexOf(b));
        if (d == 0) {
            return Distance.REPEAT;
        }
        return d == 1 ? Distance.NEAR : d <= 3 ? Distance.MID : Distance.FAR;
    }

    private static boolean isDigitKey(NewInteractionEvent e) {
        return e.eventType() == EventType.KEYSTROKE && e.value() != null && e.value().length() == 1
                && Character.isDigit(e.value().charAt(0));
    }

    private static boolean isEnter(NewInteractionEvent e) {
        return e.eventType() == EventType.KEYSTROKE && KeyCategories.ENTER.equals(KeyCategories.categoryOf(e.value()));
    }

    // Ardışık iki rakam basışı arası (down-to-down); rakam olmayan basış (Backspace, Enter vb.) çifti böler
    static Map<Distance, List<Long>> digraphs(List<NewInteractionEvent> events) {
        Map<Distance, List<Long>> result = new EnumMap<>(Distance.class);
        for (Distance d : Distance.values()) {
            result.put(d, new ArrayList<>());
        }
        NewInteractionEvent prev = null;
        for (NewInteractionEvent e : events) {
            if (!AbstractFeatureExtractor.isKeyDown(e)) {
                continue;
            }
            if (isDigitKey(e) && prev != null) {
                result.get(distance(prev.value(), e.value())).add(e.timestamp() - prev.timestamp());
            }
            prev = isDigitKey(e) ? e : null;
        }
        return result;
    }

    /**
     * Alandaki yazımı tarayıcı gibi yeniden kurar: rakam eklenir (en çok {@link #CODE_LENGTH}), Backspace siler,
     * Enter gönderir. Gönderim beklenen koda eşitse sıradaki koda geçilir; değilse yanlış sayılır ve alan
     * temizlenir, {@link #MAX_ATTEMPTS} yanlıştan sonra da sıradaki koda geçilir.
     */
    record Entry(List<Long> enterLatencies, List<Long> interCode, List<Long> codeTimes, int wrong) {

        static Entry replay(List<NewInteractionEvent> events, List<String> codes) {
            List<Long> enterLatencies = new ArrayList<>();
            List<Long> interCode = new ArrayList<>();
            List<Long> codeTimes = new ArrayList<>();
            int wrong = 0;
            int index = 0;
            int attempts = 0;
            StringBuilder typed = new StringBuilder();
            Long firstDigitAt = null;
            Long lastDigitAt = null;
            Long lastSubmitAt = null;
            for (NewInteractionEvent e : events) {
                if (index >= codes.size()) {
                    break;
                }
                if (isDigitKey(e)) {
                    if (typed.length() < CODE_LENGTH) {
                        typed.append(e.value());
                    }
                    if (firstDigitAt == null) {
                        firstDigitAt = e.timestamp();
                        if (lastSubmitAt != null) {
                            interCode.add(e.timestamp() - lastSubmitAt);
                        }
                    }
                    lastDigitAt = e.timestamp();
                } else if (AbstractFeatureExtractor.isDeletion(e)) {
                    if (!typed.isEmpty()) {
                        typed.setLength(typed.length() - 1);
                    }
                } else if (isEnter(e) && !typed.isEmpty()) {
                    if (lastDigitAt != null) {
                        enterLatencies.add(e.timestamp() - lastDigitAt);
                    }
                    if (firstDigitAt != null) {
                        codeTimes.add(e.timestamp() - firstDigitAt);
                    }
                    boolean correct = typed.toString().equals(codes.get(index));
                    attempts++;
                    if (!correct) {
                        wrong++;
                    }
                    if (correct || attempts >= MAX_ATTEMPTS) {
                        index++;
                        attempts = 0;
                    }
                    typed.setLength(0);
                    firstDigitAt = null;
                    lastDigitAt = null;
                    lastSubmitAt = e.timestamp();
                }
            }
            return new Entry(enterLatencies, interCode, codeTimes, wrong);
        }
    }

    private static double mean(List<Long> values) {
        return values.isEmpty() ? 0 : values.stream().mapToLong(Long::longValue).average().orElse(0);
    }
}
