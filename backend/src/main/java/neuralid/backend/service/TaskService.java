package neuralid.backend.service;

import neuralid.backend.db.Task;
import neuralid.backend.db.TaskRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class TaskService {

    // Sıralama: task_type (enum sırası LOGIC → MATH → PUZZLE), sonra difficulty.
    // Alfabetik string sıralamasına güvenmemek için enum sırası kullanılıyor;
    // task_id sadece aynı tip/zorluktaki görevlerin sırasını sabitlemek için.
    private static final Comparator<Task> TASK_ORDER = Comparator
            .comparing(Task::getTaskType)
            .thenComparingInt(Task::getDifficulty)
            .thenComparing(Task::getTaskId);

    private final TaskRepository taskRepository;

    public TaskService(TaskRepository taskRepository) {
        this.taskRepository = taskRepository;
    }

    @Transactional(readOnly = true)
    public Task getTask(UUID taskId) {
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new TaskNotFoundException(taskId));
    }

    @Transactional(readOnly = true)
    public List<Task> listTasks() {
        return taskRepository.findAll().stream()
                .sorted(TASK_ORDER)
                .toList();
    }
}