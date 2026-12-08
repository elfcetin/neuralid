package neuralid.backend.service;

import neuralid.backend.db.SessionStatus;
import neuralid.backend.db.Task;
import neuralid.backend.db.TaskLastSeen;
import neuralid.backend.db.TaskRepository;
import neuralid.backend.db.TaskSessionRepository;
import neuralid.backend.db.TaskType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class TaskService {

    private static final Logger log = LoggerFactory.getLogger(TaskService.class);

    // Sıralama: task_type (enum sırası), sonra difficulty.
    // Alfabetik string sıralamasına güvenmemek için enum sırası kullanılıyor;
    // task_id sadece aynı tip/zorluktaki görevlerin sırasını sabitlemek için.
    private static final Comparator<Task> TASK_ORDER = Comparator
            .comparing(Task::getTaskType)
            .thenComparingInt(Task::getDifficulty)
            .thenComparing(Task::getTaskId);

    // Bir turdaki görev tipleri, çözülme sırasıyla. CODE_ENTRY ayrı: onay ekranında frontend başlatır.
    public static final List<TaskType> ROUND_ORDER = List.of(
            TaskType.TYPING, TaskType.LOGIC, TaskType.MATH, TaskType.PUZZLE, TaskType.MOUSE);

    // Bu durumlardaki oturumların görevi "görülmüş" sayılır
    static final Set<SessionStatus> SEEN_STATUSES = Set.of(SessionStatus.SUBMITTED, SessionStatus.PROCESSED);

    private final TaskRepository taskRepository;
    private final TaskSessionRepository taskSessionRepository;

    public TaskService(TaskRepository taskRepository, TaskSessionRepository taskSessionRepository) {
        this.taskRepository = taskRepository;
        this.taskSessionRepository = taskSessionRepository;
    }

    @Transactional(readOnly = true)
    public Task getTask(UUID taskId) {
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new TaskNotFoundException(taskId));
    }

    // Aktif görevler, tip sırası ve zorluğa göre
    @Transactional(readOnly = true)
    public List<Task> listTasks() {
        return taskRepository.findByActiveTrue().stream()
                .sorted(TASK_ORDER)
                .toList();
    }

    /**
     * Katılımcının bir turu: {@link #ROUND_ORDER} sırasıyla her tipten bir aktif görev.
     * Her tipte, katılımcının SUBMITTED/PROCESSED oturumu olmayan görevlerden ilki (zorluk, id sırasıyla);
     * hepsi görülmüşse son gönderimi en eski olan. Aktif görevi olmayan tip atlanır.
     */
    @Transactional(readOnly = true)
    public List<Task> nextRound(UUID userId) {
        Map<UUID, OffsetDateTime> lastSeen = lastSeen(userId);
        Map<TaskType, List<Task>> byType = taskRepository.findByActiveTrue().stream()
                .collect(Collectors.groupingBy(Task::getTaskType));

        List<Task> round = new ArrayList<>();
        for (TaskType type : ROUND_ORDER) {
            Optional<Task> task = pick(byType.getOrDefault(type, List.of()), lastSeen);
            task.ifPresentOrElse(round::add, () -> log.warn("No active task of type {}, skipping in round", type));
        }
        return round;
    }

    // Onay ekranındaki kod girişi görevi (aktif CODE_ENTRY görevlerinden ilki)
    @Transactional(readOnly = true)
    public Task codeEntryTask() {
        return taskRepository.findByActiveTrue().stream()
                .filter(t -> t.getTaskType() == TaskType.CODE_ENTRY)
                .min(TASK_ORDER)
                .orElseThrow(() -> new TaskNotFoundException(TaskType.CODE_ENTRY));
    }

    private Map<UUID, OffsetDateTime> lastSeen(UUID userId) {
        if (userId == null) {
            return Map.of();
        }
        return taskSessionRepository.findLastSeenByParticipant(userId, SEEN_STATUSES).stream()
                .filter(s -> s.lastSubmittedAt() != null)
                .collect(Collectors.toMap(TaskLastSeen::taskId, TaskLastSeen::lastSubmittedAt));
    }

    static Optional<Task> pick(List<Task> candidates, Map<UUID, OffsetDateTime> lastSeen) {
        List<Task> ordered = candidates.stream().sorted(TASK_ORDER).toList();
        Optional<Task> unseen = ordered.stream().filter(t -> !lastSeen.containsKey(t.getTaskId())).findFirst();
        if (unseen.isPresent()) {
            return unseen;
        }
        // Hepsi görülmüş: en uzun süredir görülmeyen (eşitlikte görev sırası; min ilk eşiti döner)
        return ordered.stream().min(Comparator.comparing(t -> lastSeen.get(t.getTaskId())));
    }
}
