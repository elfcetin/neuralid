package neuralid.backend.service.bank;

import neuralid.backend.db.SessionVerification;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.FeatureExtractionService;
import neuralid.backend.service.verification.VerificationNotFoundException;
import neuralid.backend.service.verification.VerificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SegmentCompletionServiceTest {

    private final UUID bankSessionId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private final BankSessionService sessions = mock(BankSessionService.class);
    private final FeatureExtractionService extraction = mock(FeatureExtractionService.class);
    private final VerificationService verification = mock(VerificationService.class);
    private final SegmentCompletionService service = new SegmentCompletionService(sessions, extraction, verification);

    @BeforeEach
    void setUp() {
        when(verification.getEnrollSessions()).thenReturn(3);
        when(sessions.submitSegment(bankSessionId, sessionId)).thenReturn(TaskType.LOGIN);
    }

    @Test
    void submitsExtractsThenVerifies() {
        when(verification.getVerification(sessionId)).thenReturn(
                SessionVerification.verified(sessionId, UUID.randomUUID(), TaskType.LOGIN, 3, 1.5, 3.0));

        SegmentResult result = service.complete(bankSessionId, sessionId);

        assertEquals(new SegmentResult(TaskType.LOGIN, ProfileStatus.SCORED, 3, 3), result);
        InOrder order = inOrder(sessions, extraction, verification);
        order.verify(sessions).submitSegment(bankSessionId, sessionId);
        order.verify(extraction).extract(sessionId);
        order.verify(verification).verify(sessionId);
        verify(sessions, never()).completeTransfer(any());
    }

    @Test
    void extractionFailureMarksSegmentFailed() {
        doThrow(new IllegalStateException("boom")).when(extraction).extract(sessionId);

        BankException e = assertThrows(BankException.class, () -> service.complete(bankSessionId, sessionId));

        assertEquals(BankError.EXTRACTION_FAILED, e.getError());
        verify(extraction).markFailed(sessionId);
        verify(verification, never()).verify(any());
    }

    @Test
    void extractionFailureDoesNotBlockTheTransfer() {
        doThrow(new IllegalStateException("boom")).when(extraction).extract(sessionId);

        assertThrows(BankException.class, () -> service.completeTransfer(bankSessionId, sessionId));

        verify(sessions).completeTransfer(bankSessionId);
    }

    @Test
    void verificationProblemGivesUnscored() {
        when(verification.getVerification(sessionId)).thenThrow(new VerificationNotFoundException(sessionId));
        assertEquals(ProfileStatus.UNSCORED, service.complete(bankSessionId, sessionId).profileStatus());

        doThrow(new IllegalStateException("boom")).when(verification).verify(sessionId);
        assertEquals(ProfileStatus.UNSCORED, service.complete(bankSessionId, sessionId).profileStatus());
        verify(extraction, never()).markFailed(any());
    }
}
