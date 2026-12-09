package neuralid.backend.service;

import neuralid.backend.db.Task;
import neuralid.backend.db.TaskLastSeen;
import neuralid.backend.db.TaskRepository;
import neuralid.backend.db.TaskSessionRepository;
import neuralid.backend.db.TaskType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TaskServiceTest {

    private static final UUID USER = UUID.randomUUID();
    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-12-01T10:00:00Z");

    private TaskRepository tasks;
    private TaskSessionRepository sessions;
    private TaskService service;

    private final Task typing = task("70", TaskType.TYPING, 1);
    private final Task mouse = task("80", TaskType.MOUSE, 1);
    private final Task code = task("90", TaskType.CODE_ENTRY, 1);
    private final Task logicHard = task("41", TaskType.LOGIC, 3);
    private final Task logicEasyB = task("43", TaskType.LOGIC, 2);
    private final Task logicEasyA = task("42", TaskType.LOGIC, 2);
    private final Task math1 = task("51", TaskType.MATH, 2);
    private final Task math2 = task("52", TaskType.MATH, 2);
    private final Task puzzle1 = task("61", TaskType.PUZZLE, 1);
    private final Task puzzle2 = task("62", TaskType.PUZZLE, 2);

    @BeforeEach
    void setUp() {
        tasks = mock(TaskRepository.class);
        sessions = mock(TaskSessionRepository.class);
        service = new TaskService(tasks, sessions);
        when(tasks.findByActiveTrue()).thenReturn(List.of(
                mouse, logicHard, puzzle2, puzzle1, math2, code, logicEasyB, typing, math1, logicEasyA));
    }

    @Test
    void roundHasTwoTasksPerCognitiveType() {
        assertEquals(1, TaskService.tasksPerRound(TaskType.TYPING));
        assertEquals(2, TaskService.tasksPerRound(TaskType.LOGIC));
        assertEquals(2, TaskService.tasksPerRound(TaskType.MATH));
        assertEquals(2, TaskService.tasksPerRound(TaskType.PUZZLE));
        assertEquals(1, TaskService.tasksPerRound(TaskType.MOUSE));
        assertEquals(1, TaskService.tasksPerRound(TaskType.CODE_ENTRY));
        assertEquals(8, TaskService.ROUND_ORDER.size());
    }

    @Test
    void newParticipantGetsRoundInFixedTypeOrderWithEasiestTasks() {
        when(sessions.findLastSeenByParticipant(eq(USER), any())).thenReturn(List.of());

        List<Task> round = service.nextRound(USER);

        assertEquals(List.of(typing, logicEasyA, logicEasyB, math1, math2, puzzle1, puzzle2, mouse), round);
    }

    @Test
    void picksUnseenTasksFirst() {
        List<TaskLastSeen> lastSeen = List.of(seen(logicEasyA, 1), seen(typing, 1), seen(mouse, 1));
        when(sessions.findLastSeenByParticipant(eq(USER), any())).thenReturn(lastSeen);

        List<Task> round = service.nextRound(USER);

        // LOGIC: görülmemiş iki görev (zorluk sırasıyla); TYPING/MOUSE tek görevli, görülmüş olsa da gelir
        assertEquals(List.of(typing, logicEasyB, logicHard, math1, math2, puzzle1, puzzle2, mouse), round);
    }

    @Test
    void whenOnlyOneUnseenLeftFillsWithLeastSeen() {
        List<TaskLastSeen> lastSeen = List.of(
                seen(logicEasyA, 1, 3), seen(logicEasyB, 2, 1),   // logicHard görülmemiş
                seen(math1, 5, 1));                               // math2 görülmemiş
        when(sessions.findLastSeenByParticipant(eq(USER), any())).thenReturn(lastSeen);

        List<Task> round = service.nextRound(USER);

        assertEquals(List.of(logicHard, logicEasyB), round.subList(1, 3));
        assertEquals(List.of(math2, math1), round.subList(3, 5));
        assertEquals(8, round.size());
    }

    @Test
    void whenAllSeenPicksLeastSeenThenLeastRecentlySeen() {
        List<TaskLastSeen> lastSeen = List.of(
                // LOGIC: en az görülenler B ve hard (1'er kez); A 3 kez ama en eski
                seen(logicEasyA, 1, 3), seen(logicEasyB, 9, 1), seen(logicHard, 4, 1),
                // MATH: eşit sayıda görülmüş → son gönderimi en eski olan önce
                seen(math1, 7, 2), seen(math2, 3, 2),
                // PUZZLE: sayı farkı tarihten önce gelir
                seen(puzzle1, 1, 4), seen(puzzle2, 8, 2));
        when(sessions.findLastSeenByParticipant(eq(USER), any())).thenReturn(lastSeen);

        List<Task> round = service.nextRound(USER);

        assertEquals(List.of(typing, logicHard, logicEasyB, math2, math1, puzzle2, puzzle1, mouse), round);
    }

    @Test
    void poolSmallerThanSlotsGivesWhatExistsWithoutDuplicates() {
        when(tasks.findByActiveTrue()).thenReturn(List.of(typing, logicEasyA, math1, math2, puzzle1, mouse));
        List<TaskLastSeen> lastSeen = List.of(seen(logicEasyA, 1, 5));
        when(sessions.findLastSeenByParticipant(eq(USER), any())).thenReturn(lastSeen);

        List<Task> round = service.nextRound(USER);

        assertEquals(List.of(typing, logicEasyA, math1, math2, puzzle1, mouse), round);
        assertEquals(round.size(), round.stream().distinct().count());
    }

    @Test
    void onlySubmittedAndProcessedCountAsSeen() {
        assertEquals(2, TaskService.SEEN_STATUSES.size());
        assertTrue(TaskService.SEEN_STATUSES.contains(neuralid.backend.db.SessionStatus.SUBMITTED));
        assertTrue(TaskService.SEEN_STATUSES.contains(neuralid.backend.db.SessionStatus.PROCESSED));
    }

    @Test
    void roundNeverContainsCodeEntryAndSkipsMissingTypes() {
        when(tasks.findByActiveTrue()).thenReturn(List.of(code, logicEasyA, mouse));
        when(sessions.findLastSeenByParticipant(eq(USER), any())).thenReturn(List.of());

        List<Task> round = service.nextRound(USER);

        assertEquals(List.of(logicEasyA, mouse), round);
        assertFalse(round.contains(code));
    }

    @Test
    void codeEntryTaskIsTheActiveCodeEntryTask() {
        assertEquals(code, service.codeEntryTask());

        when(tasks.findByActiveTrue()).thenReturn(List.of(typing));
        assertThrows(TaskNotFoundException.class, () -> service.codeEntryTask());
    }

    private static TaskLastSeen seen(Task task, int hoursAfterT0) {
        return seen(task, hoursAfterT0, 1);
    }

    private static TaskLastSeen seen(Task task, int hoursAfterT0, long count) {
        return new TaskLastSeen(task.getTaskId(), T0.plusHours(hoursAfterT0), count);
    }

    private static Task task(String idSuffix, TaskType type, int difficulty) {
        Task task = mock(Task.class);
        when(task.getTaskId()).thenReturn(UUID.fromString("00000000-0000-0000-0000-0000000000" + idSuffix));
        when(task.getTaskType()).thenReturn(type);
        when(task.getDifficulty()).thenReturn(difficulty);
        when(task.toString()).thenReturn(type + "-" + idSuffix);
        return task;
    }
}
