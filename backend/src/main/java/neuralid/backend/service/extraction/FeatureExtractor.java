package neuralid.backend.service.extraction;

import neuralid.backend.db.TaskType;

// Strategy: her görev tipi için bir özellik çıkarma stratejisi.
// FeatureExtractorRegistry görev tipine göre doğru stratejiyi seçer.
public interface FeatureExtractor {

    TaskType supportedTaskType();

    FeatureVector extract(ExtractionContext context);
}
