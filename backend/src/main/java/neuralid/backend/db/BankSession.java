package neuralid.backend.db;

import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.util.UUID;

// Bir giriş ziyareti. accountId: iddia edilen kimlik (hesap sahibi), actorId: klavyedeki gerçek kişi.
@Entity
@Table(name = "bank_session")
public class BankSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "bank_session_id")
    private UUID bankSessionId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "actor_id", nullable = false)
    private UUID actorId;

    // Veritabanında üretilen sütun (account_id = actor_id). Yalnızca sorgularda kullanılır: yeni
    // kaydedilen nesnede dolu değildir, bu yüzden getter'ı yok.
    @Column(name = "genuine", insertable = false, updatable = false)
    private Boolean genuine;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false)
    private BankMode mode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private BankSessionStatus status;

    @Column(name = "step_up_passed", nullable = false)
    private boolean stepUpPassed;

    @Enumerated(EnumType.STRING)
    @Column(name = "transfer_status")
    private TransferStatus transferStatus;

    @Column(name = "started_at", nullable = false)
    private OffsetDateTime startedAt;

    @Column(name = "ended_at")
    private OffsetDateTime endedAt;

    protected BankSession() {
        // JPA için gerekli boş constructor
    }

    public BankSession(UUID accountId, UUID actorId, BankMode mode) {
        this.accountId = accountId;
        this.actorId = actorId;
        this.mode = mode;
        this.status = BankSessionStatus.ACTIVE;
        this.startedAt = OffsetDateTime.now();
    }

    public UUID getBankSessionId() { return bankSessionId; }
    public UUID getAccountId() { return accountId; }
    public UUID getActorId() { return actorId; }
    public BankMode getMode() { return mode; }
    public BankSessionStatus getStatus() { return status; }
    public boolean isStepUpPassed() { return stepUpPassed; }
    public TransferStatus getTransferStatus() { return transferStatus; }
    public OffsetDateTime getStartedAt() { return startedAt; }
    public OffsetDateTime getEndedAt() { return endedAt; }

    public void setTransferStatus(TransferStatus transferStatus) { this.transferStatus = transferStatus; }

    public void markStepUpPassed() { this.stepUpPassed = true; }

    // Oturumu kapatır: son durum ve bitiş zamanı birlikte yazılır
    public void close(BankSessionStatus finalStatus) {
        this.status = finalStatus;
        this.endedAt = OffsetDateTime.now();
    }
}
