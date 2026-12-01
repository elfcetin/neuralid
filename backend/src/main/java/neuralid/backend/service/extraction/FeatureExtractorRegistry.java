package neuralid.backend.service.extraction;

import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

// Görev tipine göre strateji seçimi. Yeni bir görev tipi için yeni bir
// FeatureExtractor @Component'i yazmak yeterli; burası değişmez.
@Component
public class FeatureExtractorRegistry {

    private final Map<TaskType, FeatureExtractor> extractors;

    public FeatureExtractorRegistry(List<FeatureExtractor> extractors) {
        Map<TaskType, FeatureExtractor> byType = new EnumMap<>(TaskType.class);
        for (FeatureExtractor extractor : extractors) {
            FeatureExtractor previous = byType.put(extractor.supportedTaskType(), extractor);
            if (previous != null) {
                throw new IllegalStateException("Multiple feature extractors for " + extractor.supportedTaskType()
                        + ": " + previous.getClass().getSimpleName() + ", " + extractor.getClass().getSimpleName());
            }
        }
        this.extractors = Collections.unmodifiableMap(byType);
    }

    public FeatureExtractor forTaskType(TaskType taskType) {
        FeatureExtractor extractor = extractors.get(taskType);
        if (extractor == null) {
            throw new IllegalStateException("No feature extractor registered for task type " + taskType);
        }
        return extractor;
    }
}
