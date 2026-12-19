package neuralid.backend.db;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface BankSessionRepository extends JpaRepository<BankSession, UUID> {

    // Aynı bank oturumundaki segment açma / transfer / bitirme istekleri sıraya girer
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BankSession b where b.bankSessionId = :id")
    Optional<BankSession> findByIdForUpdate(@Param("id") UUID id);
}
