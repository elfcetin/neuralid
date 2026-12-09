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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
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

    // Bir turdaki görevlerin tipleri, çözülme sırasıyla: bilişsel tiplerden ikişer görev.
    // CODE_ENTRY ayrı: onay ekranında frontend başlatır (turda bir kez).
    public static final List<TaskType> ROUND_ORDER = List.of(
            TaskType.TYPING,
            TaskType.LOGIC, TaskType.LOGIC,
            TaskType.MATH, TaskType.MATH,
            TaskType.PUZZLE, TaskType.PUZZLE,
            TaskType.MOUSE);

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
     * Bir turda bu tipten kaç görev çözüldüğü: {@link #ROUND_ORDER}'daki tekrar sayısı;
     * CODE_ENTRY turda bir kez (onay ekranında).
     */
    public static int tasksPerRound(TaskType type) {
        if (type == TaskType.CODE_ENTRY) {
            return 1;
        }
        return (int) ROUND_ORDER.stream().filter(t -> t == type).count();
    }

    /**
     * Katılımcının bir turu: {@link #ROUND_ORDER} sırasıyla, her tipten {@link #tasksPerRound} kadar
     * farklı aktif görev. Önce katılımcının SUBMITTED/PROCESSED oturumu olmayan görevler (zorluk, id
     * sırasıyla); yetmezse en az görülmüş olanlar (eşitlikte son gönderimi en eski olan).
     * Aktif görevi olmayan tip atlanır; havuz turdaki sayıdan küçükse olan kadarı verilir.
     */
    @Transactional(readOnly = true)
    public List<Task> nextRound(UUID userId) {
        Map<UUID, TaskLastSeen> seen = seen(userId);
        Map<TaskType, List<Task>> byType = taskRepository.findByActiveTrue().stream()
                .collect(Collectors.groupingBy(Task::getTaskType));

        List<Task> round = new ArrayList<>();
        for (TaskType type : new LinkedHashSet<>(ROUND_ORDER)) {
            int wanted = tasksPerRound(type);
            List<Task> picked = pick(byType.getOrDefault(type, List.of()), seen, wanted);
            if (picked.size() < wanted) {
                log.warn("Only {} active task(s) of type {} for {} slot(s) in round", picked.size(), type, wanted);
            }
            round.addAll(picked);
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

    private Map<UUID, TaskLastSeen> seen(UUID userId) {
        if (userId == null) {
            return Map.of();
        }
        return taskSessionRepository.findLastSeenByParticipant(userId, SEEN_STATUSES).stream()
                .filter(s -> s.lastSubmittedAt() != null)
                .collect(Collectors.toMap(TaskLastSeen::taskId, Function.identity()));
    }

    // En az görülen önce (görülmemiş = 0); eşitlikte son gönderimi en eski olan, sonra görev sırası.
    static List<Task> pick(List<Task> candidates, Map<UUID, TaskLastSeen> seen, int count) {
        Comparator<Task> leastSeenFirst = Comparator
                .comparingLong((Task t) -> seenCount(seen.get(t.getTaskId())))
                .thenComparing(t -> lastSubmittedAt(seen.get(t.getTaskId())),
                        Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(TASK_ORDER);
        return candidates.stream().sorted(leastSeenFirst).limit(count).toList();
    }

    private static long seenCount(TaskLastSeen s) {
        return s == null || s.seenCount() == null ? 0 : s.seenCount();
    }

    private static OffsetDateTime lastSubmittedAt(TaskLastSeen s) {
        return s == null ? null : s.lastSubmittedAt();
    }
}
