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

    int countByBankSessionId(UUID bankSessionId);

    // Oturumun görev satırı (görevin sürümü); oturum yoksa boş
    @Query("select s.task.taskId from TaskSession s where s.sessionId = :sessionId")
    Optional<UUID> findTaskIdBySessionId(@Param("sessionId") UUID sessionId);

    int countByBankSessionIdAndStatusIn(UUID bankSessionId, Collection<SessionStatus> statuses);

    // Veri toplama modunda kapanmış, verilen tiplerdeki segmentler: oturumlar zaman sırasıyla, içinde
    // segmentler açılış sırasıyla (bir segmentin riski öncekilerin kararına dayanır). FAILED'da da kurallar
    // çalışır.
    @Query("""
            select s.sessionId from TaskSession s, BankSession b
            where s.bankSessionId = b.bankSessionId
              and b.mode = neuralid.backend.db.BankMode.COLLECTION
              and s.status in (neuralid.backend.db.SessionStatus.PROCESSED, neuralid.backend.db.SessionStatus.FAILED)
              and s.task.taskType in :types
            order by b.startedAt, b.bankSessionId, s.startedAt, s.sessionId
            """)
    List<UUID> findCollectedSegmentIds(@Param("types") Collection<TaskType> types);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    // Klavyedeki kişi (bank_session.actor_id) bu tipteki bir testi daha önce bitirdi mi (SUBMITTED ya da
    // sonrası; terk edilen sayılmaz). Stroop alıştırması yalnızca ilk seferde zorunlu.
    @Query("""
            select count(s) > 0 from TaskSession s, BankSession b
            where s.bankSessionId = b.bankSessionId
              and b.actorId = :actorId
              and s.task.taskType = :type
              and s.status in (neuralid.backend.db.SessionStatus.SUBMITTED, neuralid.backend.db.SessionStatus.PROCESSED,
                               neuralid.backend.db.SessionStatus.FAILED)
            """)
    boolean actorHasCompleted(@Param("actorId") UUID actorId, @Param("type") TaskType type);

    @Query("select s from TaskSession s where s.bankSessionId = :bankSessionId and s.status = :status")
    List<TaskSession> findOpenSegmentsForUpdate(@Param("bankSessionId") UUID bankSessionId,
                                                @Param("status") SessionStatus status);
}
