package neuralid.backend.api;

import neuralid.backend.service.TaskService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    // Tüm görevler, çözülme sırasıyla (LOGIC → MATH → PUZZLE, sonra zorluk).
    // TaskResponse correctAnswer içermez.
    @GetMapping
    public List<TaskResponse> listTasks() {
        return taskService.listTasks().stream()
                .map(TaskResponse::from)
                .toList();
    }

    @GetMapping("/{taskId}")
    public TaskResponse getTask(@PathVariable UUID taskId) {
        return TaskResponse.from(taskService.getTask(taskId));
    }
}
