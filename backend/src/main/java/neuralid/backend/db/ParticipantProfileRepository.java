package neuralid.backend.db;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ParticipantProfileRepository extends JpaRepository<ParticipantProfile, ParticipantProfile.Key> {
}
