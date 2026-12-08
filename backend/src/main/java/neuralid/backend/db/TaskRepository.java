package neuralid.backend.db;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TaskRepository extends JpaRepository<Task, UUID> {

    // Yeni turlarda seçilebilecek görevler (V2'deki eski görevler active = false)
    List<Task> findByActiveTrue();
}
