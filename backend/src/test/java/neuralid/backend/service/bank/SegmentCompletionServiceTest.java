package neuralid.backend.service.bank;

import neuralid.backend.db.SessionVerification;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.FeatureExtractionService;
import neuralid.backend.service.risk.RiskAction;
import neuralid.backend.service.risk.RiskDecision;
import neuralid.backend.service.risk.RiskProperties;
import neuralid.backend.service.risk.RiskService;
import neuralid.backend.service.verification.VerificationNotFoundException;
import neuralid.backend.service.verification.VerificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
    private final RiskService risk = mock(RiskService.class);
    // LOGIN + bir test; motor tipe bağlı olmadığından TRANSFER bir test yerine geçer
    private final BatteryPlan plan = plan(List.of(TaskType.TRANSFER),
            Map.of(TaskType.LOGIN, 0.4, TaskType.TRANSFER, 0.6));
    private final SegmentCompletionService service =
            new SegmentCompletionService(sessions, extraction, verification, risk, plan,
                    mock(InputDeviceService.class));

    static BatteryPlan plan(List<TaskType> tests, Map<TaskType, Double> weights) {
        RiskProperties risk = new RiskProperties(500, 800, true, weights,
                new RiskProperties.Rules(new RiskProperties.PastePassword(350), new RiskProperties.PasteInTest(150),
                        new RiskProperties.BotTyping(400, 8, 25, 0.08),
                        new RiskProperties.PasswordHesitation(150, 5000),
                        new RiskProperties.BotMouse(400, 3, 1.0, 0.1)),
                new RiskProperties.Reasons(3, 2));
        return new BatteryPlan(new BatteryProperties(tests), risk);
    }

    @BeforeEach
    void setUp() {
        when(verification.getEnrollSessions()).thenReturn(3);
        when(sessions.submitSegment(bankSessionId, sessionId)).thenReturn(TaskType.LOGIN);
        when(risk.assess(sessionId)).thenReturn(RiskDecision.UNASSESSED);
    }

    @Test
    void submitsExtractsVerifiesThenAssesses() {
        when(verification.getVerification(sessionId)).thenReturn(
                SessionVerification.verified(sessionId, UUID.randomUUID(), TaskType.LOGIN, 3, 1.5, 3.0));

        SegmentResult result = service.complete(bankSessionId, sessionId);

        assertEquals(new SegmentResult(TaskType.LOGIN, ProfileStatus.SCORED, 3, 3, RiskDecision.UNASSESSED,
                TaskType.TRANSFER, false), result);
        InOrder order = inOrder(sessions, extraction, verification, risk);
        order.verify(sessions).submitSegment(bankSessionId, sessionId);
        order.verify(extraction).extract(sessionId);
        order.verify(verification).verify(sessionId);
        order.verify(risk).assess(sessionId);
        // Sırada test var: oturum açık kalır
        verify(sessions, never()).completeIfFinished(any());
    }

    @Test
    void lastSegmentCompletesTheSession() {
        when(sessions.submitSegment(bankSessionId, sessionId)).thenReturn(TaskType.TRANSFER);
        when(sessions.completeIfFinished(bankSessionId)).thenReturn(true);
        RiskDecision blocked = new RiskDecision(RiskAction.BLOCK, null);
        when(risk.assess(sessionId)).thenReturn(blocked);

        SegmentResult result = service.complete(bankSessionId, sessionId);

        assertNull(result.nextSegment());
        assertTrue(result.sessionCompleted());
        assertEquals(blocked, result.decision());   // DEMO sonucu
        InOrder order = inOrder(risk, sessions);
        order.verify(risk).assess(sessionId);
        order.verify(sessions).completeIfFinished(bankSessionId);
    }

    @Test
    void loginIsLastWhenTheBatteryIsEmpty() {
        SegmentCompletionService loginOnly = new SegmentCompletionService(sessions, extraction, verification, risk,
                plan(List.of(), Map.of(TaskType.LOGIN, 1.0)), mock(InputDeviceService.class));
        when(sessions.completeIfFinished(bankSessionId)).thenReturn(true);

        SegmentResult result = loginOnly.complete(bankSessionId, sessionId);

        assertNull(result.nextSegment());
        assertTrue(result.sessionCompleted());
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
    void extractionFailureStillCompletesTheSession() {
        when(sessions.submitSegment(bankSessionId, sessionId)).thenReturn(TaskType.TRANSFER);
        doThrow(new IllegalStateException("boom")).when(extraction).extract(sessionId);
        when(risk.assess(sessionId)).thenReturn(new RiskDecision(RiskAction.BLOCK, null));

        assertThrows(BankException.class, () -> service.complete(bankSessionId, sessionId));

        verify(risk).assess(sessionId);     // karar yine kaydedilir
        verify(sessions).completeIfFinished(bankSessionId);
    }

    @Test
    void riskFailureDoesNotInterruptTheFlow() {
        when(risk.assess(sessionId)).thenThrow(new IllegalStateException("boom"));

        SegmentResult result = service.complete(bankSessionId, sessionId);
        assertEquals(RiskDecision.UNASSESSED, result.decision());
        assertEquals(TaskType.TRANSFER, result.nextSegment());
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
