package neuralid.backend.service.extraction;

import neuralid.backend.db.TaskType;

// Test için: yalnızca AbstractFeatureExtractor'ın ortak özelliklerini çıkarır. Ortak özellikler
// LOGIC/MATH/PUZZLE kaldırıldıktan sonra bunun üzerinden test edilir.
final class CommonOnlyFeatureExtractor extends AbstractFeatureExtractor {

    private final TaskType taskType;

    CommonOnlyFeatureExtractor(TaskType taskType) {
        this.taskType = taskType;
    }

    @Override
    public TaskType supportedTaskType() {
        return taskType;
    }

    @Override
    protected void addTaskSpecificFeatures(ExtractionContext context, FeatureVector.Builder builder) {
        // ortak özellikler dışında yok
    }
}
