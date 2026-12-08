package neuralid.backend.service;

import neuralid.backend.db.TaskType;

import java.util.UUID;

public class TaskNotFoundException extends RuntimeException {
    public TaskNotFoundException(UUID taskId) {
        super("Task not found: " + taskId);
    }

    public TaskNotFoundException(TaskType taskType) {
        super("No active task of type " + taskType);
    }
}
