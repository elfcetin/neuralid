package neuralid.backend.db;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ParticipantRepository extends JpaRepository<Participant, UUID> {

    // Doğrulama aynı katılımcının oturumlarını sırayla işlesin diye satırı kilitler:
    // eşzamanlı iki oturum aynı profili iki kez oluşturmaya çalışmaz.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Participant p where p.participantId = :participantId")
    Optional<Participant> findByIdForUpdate(@Param("participantId") UUID participantId);
}
