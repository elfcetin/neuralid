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

    // Aktif görevler, tip sırası ve zorluğa göre. TaskResponse correctAnswer içermez.
    @GetMapping
    public List<TaskResponse> listTasks() {
        return taskService.listTasks().stream()
                .map(TaskResponse::from)
                .toList();
    }

    // Katılımcının bir turu, çözülme sırasıyla: TYPING, LOGIC ×2, MATH ×2, PUZZLE ×2, MOUSE.
    // Bilişsel görevler önce katılımcının henüz göndermediklerinden, kalmazsa en az gördüklerinden seçilir.
    @GetMapping("/next")
    public List<TaskResponse> nextRound(@RequestParam("userID") UUID userId) {
        return taskService.nextRound(userId).stream()
                .map(TaskResponse::from)
                .toList();
    }

    // Onay ekranındaki katılımcı kodu girişi görevi
    @GetMapping("/code-entry")
    public TaskResponse codeEntryTask() {
        return TaskResponse.from(taskService.codeEntryTask());
    }

    @GetMapping("/{taskId}")
    public TaskResponse getTask(@PathVariable UUID taskId) {
        return TaskResponse.from(taskService.getTask(taskId));
    }
}
