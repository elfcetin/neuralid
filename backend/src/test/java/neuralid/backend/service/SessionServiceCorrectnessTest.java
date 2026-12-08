package neuralid.backend.service;

import neuralid.backend.db.Task;
import neuralid.backend.db.TaskType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SessionServiceCorrectnessTest {

    private static final String TEXT = "Bugün hava güzel, yarın da sınavım var.";

    @Test
    void typingRequiresExactMatchExceptSurroundingWhitespace() {
        Task typing = task(TaskType.TYPING, TEXT);
        assertTrue(SessionService.isCorrect(typing, TEXT));
        assertTrue(SessionService.isCorrect(typing, "  " + TEXT + " "));
        assertFalse(SessionService.isCorrect(typing, "bugün hava güzel, yarın da sınavım var."));
        assertFalse(SessionService.isCorrect(typing, "Bugün hava güzel yarın da sınavım var."));
    }

    @Test
    void otherTypesIgnoreCaseAndWhitespace() {
        assertTrue(SessionService.isCorrect(task(TaskType.LOGIC, "25"), " 25 "));
        assertTrue(SessionService.isCorrect(task(TaskType.MOUSE, "DONE"), "done"));
    }

    private static Task task(TaskType type, String answer) {
        Task task = mock(Task.class);
        when(task.getTaskType()).thenReturn(type);
        when(task.getCorrectAnswer()).thenReturn(answer);
        return task;
    }
}
