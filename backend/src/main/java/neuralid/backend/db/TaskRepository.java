package neuralid.backend.db;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskRepository extends JpaRepository<Task, UUID> {

    /**
     * Bir test tipinin hesabın içerik dilindeki etkin görevi (V14). Dile bağlı görevlerde (PARAGRAPH, STROOP)
     * o dilin satırı; dilden bağımsızlarda (language null) tek satır. Önce dil eşleşmesi gelir.
     */
    @Query("SELECT t FROM Task t WHERE t.taskType = :type AND t.active = true "
            + "AND (t.language = :language OR t.language IS NULL) "
            + "ORDER BY CASE WHEN t.language IS NULL THEN 1 ELSE 0 END")
    List<Task> findActiveFor(@Param("type") TaskType type, @Param("language") ContentLanguage language);

    default Optional<Task> findActive(TaskType type, ContentLanguage language) {
        return findActiveFor(type, language).stream().findFirst();
    }
}
