package neuralid.backend.db;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskSessionRepository extends JpaRepository<TaskSession, UUID> {

    // Satırı kilitleyerek okur: aynı oturuma eşzamanlı iki submit gelirse ikincisi
    // birincinin bitmesini bekler ve status'u SUBMITTED görür (409).
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from TaskSession s join fetch s.task where s.sessionId = :sessionId")
    Optional<TaskSession> findByIdForUpdate(@Param("sessionId") UUID sessionId);

    // Katılımcının verilen durumlardaki oturumlarından, görev başına son gönderim anı ve gönderim sayısı
    @Query("""
            select new neuralid.backend.db.TaskLastSeen(s.task.taskId, max(s.submittedAt), count(s))
            from TaskSession s
            where s.participant.participantId = :participantId
              and s.status in :statuses
            group by s.task.taskId
            """)
    List<TaskLastSeen> findLastSeenByParticipant(@Param("participantId") UUID participantId,
                                                 @Param("statuses") Collection<SessionStatus> statuses);
}
