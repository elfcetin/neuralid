package neuralid.backend.service.extraction;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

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
 * <p>Paragraf, Türkçede sık geçen harf çiftleri ({@link #DIGRAPHS}) her oturumda en az
 * {@link #MIN_OCCURRENCES} kez yazılacak şekilde seçildi. Tek örnekli çiftlerin süresi oturumdan oturuma
 * çok oynar; her çiftin birkaç örneğinin ortalaması profili kararlı tutar. Metin ayrıca Türkçeye özgü
 * harflerin hepsini (ç, ğ, ı, ö, ş, ü), büyük harfleri (Shift), virgül ve noktayı içerir.
 *
 * <p>Özellikler ({@code para_} önekli; skora yalnızca bunlar girer, bkz. {@code ScaledManhattan.isScored}):
 * <ul>
 *   <li>{@link CodeEntryFeatureExtractor} özellikleri: dwell/flight ortalama ve sapma, toplam yazma süresi,
 *       duraksama ve düzeltme sayısı.</li>
 *   <li>{@code para_dwell_<c>}: metinde en az {@link #MIN_OCCURRENCES} kez geçen her harf ve boşluk için
 *       basılı tutma süresi ({@link #DWELL_CHARACTERS}).</li>
 *   <li>{@code para_flight_<a>_<b>}: {@link #DIGRAPHS}'taki her çift için geçiş süresi.</li>
 *   <li>{@code para_flight_LETTER_SPACE}, {@code para_flight_SPACE_LETTER}: kelime sonu ve başı.</li>
 * </ul>
 * Fare hızı/düzlüğü, pasteCount ve tabSwitchCount vektörde durur ama skora girmez.
 *
 * <p>Metin değişirse özellik adları ve dağılımları değişir: mevcut PARAGRAPH profilleri geçersiz olur.
 * Metnin veritabanındaki kopyası (task.content, istemciye segment açılırken verilir) V9 migration'ındadır;
 * ikisi aynı olmalı (ParagraphFeatureExtractorTest denetler).
 */
@Component
public class ParagraphFeatureExtractor implements FeatureExtractor {

    public static final String TEXT = "Sabah erkenden kalkıp pencereyi açtım. Hava serin, sokaklar henüz sessizdi. "
            + "Kahvemi alıp balkona çıktım ve karşıdaki ağaçlara baktım. Kuşlar dallarda ötüyor, çocuklar okula "
            + "doğru yürüyordu. Bugün işler yoğun olacak ama acele etmeden, adım adım ilerlemek en iyisi. "
            + "Akşam da annemle kısa bir yürüyüş yapmayı planlıyorum.";

    // Bir özelliğin her oturumda dayandığı en az örnek sayısı (metinde geçme sayısı)
    public static final int MIN_OCCURRENCES = 4;

    // Tasarlanan harf çiftleri (küçük harf); her biri metinde en az MIN_OCCURRENCES kez geçer
    public static final List<String> DIGRAPHS = List.of(
            "la", "ar", "en", "er", "le", "ak", "ka", "al", "da", "ım", "yo");

    private static final Locale TURKISH = Locale.forLanguageTag("tr");

    // Metinde en az MIN_OCCURRENCES kez geçen harfler ve boşluk, ilk görülme sırasıyla
    public static final SequencedSet<String> DWELL_CHARACTERS = frequentCharacters(TEXT, MIN_OCCURRENCES);

    private static final List<String[]> DIGRAPH_PAIRS = DIGRAPHS.stream()
            .map(d -> d.codePoints().mapToObj(Character::toString).toArray(String[]::new))
            .toList();

    private static final List<String[]> WORD_BOUNDARY = List.of(
            new String[]{LETTER, SPACE}, new String[]{SPACE, LETTER});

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

        FeatureVector.Builder builder = FeatureVector.builder();
        CodeEntryFeatureExtractor.putFeatures(categoryVisits, field.prefix(), builder);
        TypingFeatureExtractor.putTextFeatures(rawVisits, DWELL_CHARACTERS, DIGRAPH_PAIRS, field.prefix(), builder);
        TypingFeatureExtractor.putCategoryPairFeatures(categoryVisits, WORD_BOUNDARY, field.prefix(), builder);

        AbstractFeatureExtractor.putMouseFeatures(categorized, builder);
        return builder
                .put(SegmentFeatures.PASTE_COUNT, SegmentFeatures.pasteCount(categorized))
                .put(SegmentFeatures.TAB_SWITCH_COUNT, SegmentFeatures.tabSwitchCount(categorized))
                .build();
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
