package neuralid.backend.db;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BehaviorVectorRepository extends JpaRepository<BehaviorVector, UUID> {

    boolean existsBySessionId(UUID sessionId);

    Optional<BehaviorVector> findBySessionId(UUID sessionId);

    // Profil kurmaya uygun vektörler: hesabın verilen görev sürümündeki (task satırı), verilen durumdaki
    // oturumlarından yalnızca hesap sahibinin kendisinin (genuine) COLLECTION modunda yaptıkları. Saldırgan ve
    // demo oturumları, bank oturumu olmayan eski görev oturumları ve görevin başka sürümlerinin oturumları
    // (ör. V13'te kısalan testlerin uzun hâli) gelmez. Gönderim sırasına göre (eşitlikte session_id ile
    // kararlı sıra).
    @Query("""
            select v from BehaviorVector v, TaskSession s, BankSession b
            where v.sessionId = s.sessionId
              and s.bankSessionId = b.bankSessionId
              and b.genuine = true
              and b.mode = neuralid.backend.db.BankMode.COLLECTION
              and s.participant.participantId = :participantId
              and s.task.taskId = :taskId
              and s.status = :status
            order by s.submittedAt asc, s.sessionId asc
            """)
    List<BehaviorVector> findForParticipant(@Param("participantId") UUID participantId,
                                            @Param("taskId") UUID taskId,
                                            @Param("status") SessionStatus status);
}
