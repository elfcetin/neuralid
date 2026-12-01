package neuralid.backend.service;

import neuralid.backend.db.SessionStatus;
import java.util.UUID;

public class SessionNotActiveException extends RuntimeException {
    public SessionNotActiveException(UUID sessionId, SessionStatus status) {
        super("Session " + sessionId + " is not STARTED (current status: " + status + ")");
    }
}
