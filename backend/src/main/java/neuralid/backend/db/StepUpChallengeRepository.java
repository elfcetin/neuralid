package neuralid.backend.db;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface StepUpChallengeRepository extends JpaRepository<StepUpChallenge, UUID> {

    List<StepUpChallenge> findByBankSessionId(UUID bankSessionId);
}
