package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

@Component
public class PuzzleFeatureExtractor extends AbstractFeatureExtractor {

    public static final String PUZZLE_CELL_CLICK_COUNT = "puzzleCellClickCount";
    public static final String DISTINCT_PUZZLE_CELL_COUNT = "distinctPuzzleCellCount";

    // PuzzleView: ızgara hücreleri "grid-cell-N", eşleştirme hedefi "match-target-N"
    static final Pattern PUZZLE_CELL_ID = Pattern.compile("^(grid-cell|match-target)-\\d+$");

    @Override
    public TaskType supportedTaskType() {
        return TaskType.PUZZLE;
    }

    @Override
    protected void addTaskSpecificFeatures(ExtractionContext context, FeatureVector.Builder builder) {
        List<String> cellClicks = context.events().stream()
                .filter(e -> e.eventType() == EventType.MOUSE_CLICK)
                .map(NewInteractionEvent::value)
                .filter(v -> v != null && PUZZLE_CELL_ID.matcher(v).matches())
                .toList();

        // Bulmaca üzerinde ne kadar gezinildiği: toplam hücre tıklaması ve kaç farklı hücreye bakıldığı
        builder.put(PUZZLE_CELL_CLICK_COUNT, cellClicks.size());
        builder.put(DISTINCT_PUZZLE_CELL_COUNT, cellClicks.stream().distinct().count());
    }
}
