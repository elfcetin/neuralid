package neuralid.backend.service.bank;

// docs/API.md'deki hata kodları ve HTTP durumları. Ad, cevaptaki "code" alanıdır.
public enum BankError {

    VALIDATION(400),
    CONSENT_REQUIRED(400),
    INVALID_CREDENTIALS(401),
    ADMIN_TOKEN_INVALID(401),
    ACTOR_MISMATCH(403),
    SYNTHETIC_FORBIDDEN(403),
    BANK_SESSION_NOT_FOUND(404),
    SEGMENT_NOT_FOUND(404),
    CHALLENGE_NOT_FOUND(404),
    USERNAME_TAKEN(409),
    SYNTHETIC_MISMATCH(409),
    BANK_SESSION_CLOSED(409),
    SEGMENT_OUT_OF_ORDER(409),
    SEGMENT_NOT_ACTIVE(409),
    SESSION_NOT_FINISHED(409),
    DEMO_ONLY(409),
    STEP_UP_DISABLED(409),
    CHALLENGE_EXPIRED(410),
    WRONG_CODE(422),
    TOO_MANY_ATTEMPTS(429),
    EXTRACTION_FAILED(500);

    private final int status;

    BankError(int status) {
        this.status = status;
    }

    public int status() {
        return status;
    }
}
