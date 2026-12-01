package neuralid.backend.db;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface BehaviorVectorRepository extends JpaRepository<BehaviorVector, UUID> {

    boolean existsBySessionId(UUID sessionId);
}
