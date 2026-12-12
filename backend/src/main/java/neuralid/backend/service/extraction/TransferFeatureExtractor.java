package neuralid.backend.service.extraction;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static neuralid.backend.service.extraction.KeyCategories.DIGIT;
import static neuralid.backend.service.extraction.KeyCategories.LETTER;
import static neuralid.backend.service.extraction.KeyCategories.SPACE;

/**
 * TRANSFER segmenti.
 * <ul>
 *   <li>Her alanda ({@code rcpt_*, iban_*, amt_*, desc_*}) {@link CodeEntryFeatureExtractor} özellikleri.</li>
 *   <li>Alıcı, IBAN ve tutarda ayrıca kategori çifti başına flight, ör. {@code iban_flight_DIGIT_DIGIT}.</li>
 *   <li>Açıklamada ham tuşla, {@link #DESCRIPTION_TEXT}'teki her karakter için {@code desc_dwell_<c>} ve
 *       her çift için {@code desc_flight_<a>_<b>} ({@link TypingFeatureExtractor} kuralları).</li>
 *   <li>Fare hızı ve düzlüğü, pasteCount, tabSwitchCount.</li>
 * </ul>
 */
@Component
public class TransferFeatureExtractor implements FeatureExtractor {

    /**
     * Talimat kartındaki sabit açıklamanın tek kaynağı; istemciye GET /bank/instructions ile verilir
     * (frontend/src/bank/instructions.js 5. adımda oradan okuyacak, o zamana kadar aynı metni taşır).
     * Değişirse özellik adları da değişir ve mevcut TRANSFER profilleri geçersiz olur.
     */
    public static final String DESCRIPTION_TEXT = "Aralık ayı kira payı, teşekkürler";

    // Yalnızca talimattaki değer yazılırken her oturumda oluşan çiftler. IBAN'da boşluk, tutarda ",00"
    // isteğe bağlı: çiftleri bir oturumda var, diğerinde 0 olur ve gerçek kullanıcıyı reddettirirdi.
    private static final Map<BankField, List<String[]>> CATEGORY_PAIRS = Map.of(
            BankField.RECIPIENT, List.of(pair(LETTER, LETTER), pair(LETTER, SPACE), pair(SPACE, LETTER)),
            BankField.IBAN, List.of(pair(LETTER, LETTER), pair(LETTER, DIGIT), pair(DIGIT, DIGIT)),
            BankField.AMOUNT, List.<String[]>of(pair(DIGIT, DIGIT)));

    @Override
    public TaskType supportedTaskType() {
        return TaskType.TRANSFER;
    }

    @Override
    public FeatureVector extract(ExtractionContext context) {
        List<NewInteractionEvent> categorized = context.categorized();
        FieldEvents categoryFields = FieldEvents.split(categorized);

        FeatureVector.Builder builder = FeatureVector.builder();
        for (BankField field : List.of(BankField.RECIPIENT, BankField.IBAN, BankField.AMOUNT)) {
            var visits = categoryFields.visits(field);
            CodeEntryFeatureExtractor.putFeatures(visits, field.prefix(), builder);
            TypingFeatureExtractor.putCategoryPairFeatures(visits, CATEGORY_PAIRS.get(field), field.prefix(), builder);
        }

        BankField description = BankField.DESCRIPTION;
        CodeEntryFeatureExtractor.putFeatures(categoryFields.visits(description), description.prefix(), builder);
        TypingFeatureExtractor.putTextFeatures(FieldEvents.split(context.events()).visits(description),
                DESCRIPTION_TEXT, description.prefix(), builder);

        AbstractFeatureExtractor.putMouseFeatures(categorized, builder);
        return builder
                .put(SegmentFeatures.PASTE_COUNT, SegmentFeatures.pasteCount(categorized))
                .put(SegmentFeatures.TAB_SWITCH_COUNT, SegmentFeatures.tabSwitchCount(categorized))
                .build();
    }

    private static String[] pair(String a, String b) {
        return new String[]{a, b};
    }
}
