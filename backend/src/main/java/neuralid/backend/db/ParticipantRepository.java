package neuralid.backend.db;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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

    // Katılımcıyı istekteki onayla ekler; zaten varsa onayı günceller. ON CONFLICT: eşzamanlı istekler
    // çakışmaz.
    @Modifying
    @Query(value = """
            INSERT INTO participant (participant_id, consent_given) VALUES (:participantId, :consentGiven)
            ON CONFLICT (participant_id) DO UPDATE SET consent_given = EXCLUDED.consent_given
            WHERE participant.consent_given IS DISTINCT FROM EXCLUDED.consent_given
            """, nativeQuery = true)
    void recordConsent(@Param("participantId") UUID participantId, @Param("consentGiven") boolean consentGiven);

    // Yeni katılımcıyı sentetik işaretiyle ekler; var olanın işaretine dokunmaz (onay recordConsent'te)
    @Modifying
    @Query(value = """
            INSERT INTO participant (participant_id, consent_given, synthetic)
            VALUES (:participantId, :consentGiven, :synthetic)
            ON CONFLICT (participant_id) DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("participantId") UUID participantId, @Param("consentGiven") boolean consentGiven,
                        @Param("synthetic") boolean synthetic);

    // participant.synthetic (V8); katılımcı yoksa boş
    @Query(value = "SELECT synthetic FROM participant WHERE participant_id = :participantId", nativeQuery = true)
    Optional<Boolean> findSynthetic(@Param("participantId") UUID participantId);
}
