package neuralid.backend.db;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "task")
public class Task {

    @Id
    @Column(name = "task_id")
    private UUID taskId;

    @Enumerated(EnumType.STRING)
    @Column(name = "task_type", nullable = false)
    private TaskType taskType;

    @Column(nullable = false)
    private int difficulty;

    @Column(nullable = false)
    private String content;

    @Column(name = "correct_answer", nullable = false)
    private String correctAnswer;

    // false: eski (V2) görev; yeni turlarda seçilmez ama eski oturumlar ona bağlı kalır
    @Column(nullable = false)
    private boolean active;

    // İçerik dili (V14): dile bağlı görevlerde (PARAGRAPH, STROOP) TR ya da EN; dilden bağımsızlarda null
    @Enumerated(EnumType.STRING)
    private ContentLanguage language;

    protected Task() {
        // JPA için gerekli boş constructor
    }

    public UUID getTaskId() { return taskId; }
    public TaskType getTaskType() { return taskType; }
    public int getDifficulty() { return difficulty; }
    public String getContent() { return content; }
    public String getCorrectAnswer() { return correctAnswer; }
    public boolean isActive() { return active; }
    public ContentLanguage getLanguage() { return language; }
}