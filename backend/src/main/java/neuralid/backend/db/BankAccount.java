package neuralid.backend.db;

import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.util.UUID;

// Demo hesabı. Kullanıcı adı saklanmaz: participant_id = UUIDv5(kod), bkz. ParticipantIds.
@Entity
@Table(name = "bank_account")
public class BankAccount {

    @Id
    @Column(name = "participant_id")
    private UUID participantId;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    // Testlerin içerik dili (V14); kayıtta belirlenir, değişmez
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContentLanguage language = ContentLanguage.TR;

    protected BankAccount() {
        // JPA için gerekli boş constructor
    }

    public BankAccount(UUID participantId, String passwordHash) {
        this(participantId, passwordHash, ContentLanguage.TR);
    }

    public BankAccount(UUID participantId, String passwordHash, ContentLanguage language) {
        this.participantId = participantId;
        this.passwordHash = passwordHash;
        this.createdAt = OffsetDateTime.now();
        this.language = language == null ? ContentLanguage.TR : language;
    }

    public UUID getParticipantId() { return participantId; }
    public String getPasswordHash() { return passwordHash; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public ContentLanguage getLanguage() { return language; }
}
