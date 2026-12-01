package neuralid.backend.service.extraction;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

@Component
public class MathFeatureExtractor extends AbstractFeatureExtractor {

    public static final String DIGIT_CORRECTION_RATE = "digitCorrectionRate";

    @Override
    public TaskType supportedTaskType() {
        return TaskType.MATH;
    }

    @Override
    protected void addTaskSpecificFeatures(ExtractionContext context, FeatureVector.Builder builder) {
        builder.put(DIGIT_CORRECTION_RATE, digitCorrectionRate(inputEvents(context.events())));
    }

    /**
     * Yazılan rakamların ne kadarının silindiği (0..1).
     *
     * <p>Logda imleç konumu olmadığı için cevap kutusu imleç hep sonda varsayılarak yeniden
     * kurulur: karakter → sona ekle, DELETION → sondakini sil. Silinen karakter rakamsa
     * düzeltme sayılır. Ok tuşlarıyla ortadan düzeltme yapılırsa bu bir yaklaşımdır.
     */
    static double digitCorrectionRate(List<NewInteractionEvent> input) {
        Deque<Character> buffer = new ArrayDeque<>();
        int typedDigits = 0;
        int correctedDigits = 0;

        for (NewInteractionEvent event : input) {
            if (isCharacterKeystroke(event)) {
                char c = event.value().charAt(0);
                buffer.addLast(c);
                if (Character.isDigit(c)) {
                    typedDigits++;
                }
            } else if (isDeletion(event) && !buffer.isEmpty()) {
                if (Character.isDigit(buffer.removeLast())) {
                    correctedDigits++;
                }
            }
        }
        return typedDigits == 0 ? 0.0 : (double) correctedDigits / typedDigits;
    }
}
