package neuralid.backend.service.extraction;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class LogicFeatureExtractor extends AbstractFeatureExtractor {

    public static final String ANSWER_REVISION_COUNT = "answerRevisionCount";

    @Override
    public TaskType supportedTaskType() {
        return TaskType.LOGIC;
    }

    @Override
    protected void addTaskSpecificFeatures(ExtractionContext context, FeatureVector.Builder builder) {
        builder.put(ANSWER_REVISION_COUNT, answerRevisionCount(inputEvents(context.categorized())));
    }

    // Cevabı değiştirme sayısı: silmeden sonra yeniden yazmaya geçiş (DELETION → karakter).
    // Sadece silip bırakmak (ardından yazmamak) revizyon sayılmaz.
    static int answerRevisionCount(List<NewInteractionEvent> input) {
        int revisions = 0;
        for (int i = 1; i < input.size(); i++) {
            if (isCharacterKeystroke(input.get(i)) && isDeletion(input.get(i - 1))) {
                revisions++;
            }
        }
        return revisions;
    }
}
