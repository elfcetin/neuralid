package neuralid.backend.service.verification;

import neuralid.backend.db.BehaviorVector;
import neuralid.backend.db.BehaviorVectorRepository;
import neuralid.backend.db.Participant;
import neuralid.backend.db.ParticipantProfile;
import neuralid.backend.db.ParticipantProfileRepository;
import neuralid.backend.db.ParticipantRepository;
import neuralid.backend.db.SessionStatus;
import neuralid.backend.db.SessionVerification;
import neuralid.backend.db.SessionVerificationRepository;
import neuralid.backend.db.Task;
import neuralid.backend.db.TaskSession;
import neuralid.backend.db.TaskSessionRepository;
import neuralid.backend.db.TaskType;
import neuralid.backend.db.VerificationStatus;
import neuralid.backend.service.extraction.AbstractFeatureExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VerificationServiceTest {

    private static final double EPS = 1e-9;
    private static final int ROUNDS = 3;
    // TYPING turda bir kez → K = 3 oturum
    private static final int K = 3;
    private static final double THRESHOLD = 3.0;
    private static final String[] NAMES = {"a", "b"};

    private final UUID participantId = UUID.randomUUID();
    // Oluşturulan oturumların görev tipi; bilişsel tip testleri değiştirir
    private TaskType type = TaskType.TYPING;

    private TaskSessionRepository sessions;
    private BehaviorVectorRepository vectors;
    private ParticipantProfileRepository profiles;
    private SessionVerificationRepository verifications;
    private VerificationService service;

    // Katılımcının PROCESSED oturumlarının vektörleri, gönderim sırasıyla
    private final List<BehaviorVector> processed = new ArrayList<>();
    // Profil deposu: save edilen profil sonraki findById'de döner
    private final AtomicReference<ParticipantProfile> storedProfile = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        sessions = mock(TaskSessionRepository.class);
        vectors = mock(BehaviorVectorRepository.class);
        profiles = mock(ParticipantProfileRepository.class);
        verifications = mock(SessionVerificationRepository.class);
        ParticipantRepository participants = mock(ParticipantRepository.class);

        service = new VerificationService(sessions, participants, vectors, profiles, verifications, ROUNDS, THRESHOLD);

        when(vectors.findForParticipant(eq(participantId), any(), eq(SessionStatus.PROCESSED))).thenReturn(processed);
        when(profiles.findById(any())).thenAnswer(inv -> Optional.ofNullable(storedProfile.get()));
        when(profiles.save(any())).thenAnswer(inv -> {
            storedProfile.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
    }

    @Test
    void belowKSessionIsEnrollingAndNoProfileIsCreated() {
        process(NAMES, 1, 10);
        UUID second = process(NAMES, 2, 20);

        service.verify(second);

        SessionVerification v = savedVerification();
        assertEquals(VerificationStatus.ENROLLING, v.getStatus());
        assertEquals(2, v.getEnrolledCount());
        assertNull(v.getScore());
        assertNull(v.getThreshold());
        verify(profiles, never()).save(any());
    }

    @Test
    void sessionsWithOtherFeatureNamesAreNotCounted() {
        process(new String[]{"old"}, 99);
        process(NAMES, 1, 10);
        UUID current = process(NAMES, 2, 20);

        service.verify(current);

        assertEquals(2, savedVerification().getEnrolledCount());
        verify(profiles, never()).save(any());
    }

    @Test
    void reachingKCreatesProfileFromFirstKSessions() {
        UUID s1 = process(NAMES, 1, 10);
        UUID s2 = process(NAMES, 2, 20);
        UUID s3 = process(NAMES, 3, 30);

        service.verify(s3);

        ArgumentCaptor<ParticipantProfile> captor = ArgumentCaptor.forClass(ParticipantProfile.class);
        verify(profiles).save(captor.capture());
        ParticipantProfile p = captor.getValue();
        assertEquals(participantId, p.getParticipantId());
        assertEquals(TaskType.TYPING, p.getTaskType());
        assertArrayEquals(NAMES, p.getFeatureNames());
        assertArrayEquals(new double[]{2, 20}, p.getMeans(), EPS);
        assertArrayEquals(new double[]{2.0 / 3, 20.0 / 3}, p.getMads(), EPS);
        assertArrayEquals(new UUID[]{s1, s2, s3}, p.getSessionIds());

        SessionVerification v = savedVerification();
        assertEquals(VerificationStatus.ENROLLING, v.getStatus());
        assertEquals(K, v.getEnrolledCount());
        assertNull(v.getScore());
    }

    @Test
    void enrollSessionsIsThreeRoundsTimesTasksPerRound() {
        assertEquals(3, service.getEnrollSessions(TaskType.TYPING));
        assertEquals(3, service.getEnrollSessions(TaskType.MOUSE));
        assertEquals(3, service.getEnrollSessions(TaskType.CODE_ENTRY));
        assertEquals(6, service.getEnrollSessions(TaskType.LOGIC));
        assertEquals(6, service.getEnrollSessions(TaskType.MATH));
        assertEquals(6, service.getEnrollSessions(TaskType.PUZZLE));
    }

    @Test
    void cognitiveTypeIsStillEnrollingAfterThreeSessions() {
        type = TaskType.MATH;
        process(NAMES, 1, 10);
        process(NAMES, 2, 20);
        process(NAMES, 3, 30);
        process(NAMES, 4, 40);
        UUID fifth = process(NAMES, 5, 50);

        service.verify(fifth);

        SessionVerification v = savedVerification();
        assertEquals(VerificationStatus.ENROLLING, v.getStatus());
        assertEquals(5, v.getEnrolledCount());
        verify(profiles, never()).save(any());
    }

    @Test
    void cognitiveTypeProfileIsBuiltFromFirstSixSessions() {
        type = TaskType.LOGIC;
        List<UUID> ids = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            ids.add(process(NAMES, i, 10 * i));
        }

        service.verify(ids.get(5));

        ArgumentCaptor<ParticipantProfile> captor = ArgumentCaptor.forClass(ParticipantProfile.class);
        verify(profiles).save(captor.capture());
        ParticipantProfile p = captor.getValue();
        assertEquals(TaskType.LOGIC, p.getTaskType());
        assertArrayEquals(ids.toArray(UUID[]::new), p.getSessionIds());
        assertArrayEquals(new double[]{3.5, 35}, p.getMeans(), EPS);

        SessionVerification v = savedVerification();
        assertEquals(VerificationStatus.ENROLLING, v.getStatus());
        assertEquals(6, v.getEnrolledCount());

        // 7. oturum profile göre doğrulanır
        UUID seventh = process(NAMES, 3.5, 35);
        service.verify(seventh);
        ArgumentCaptor<SessionVerification> all = ArgumentCaptor.forClass(SessionVerification.class);
        verify(verifications, times(2)).save(all.capture());
        assertEquals(VerificationStatus.ACCEPTED, all.getAllValues().get(1).getStatus());
        assertEquals(0.0, all.getAllValues().get(1).getScore(), EPS);
    }

    @Test
    void sessionCloseToProfileIsAccepted() {
        givenProfile();
        // |3-2|/(2/3) = 1.5, |20-20| = 0 → 0.75
        UUID current = process(NAMES, 3, 20);

        service.verify(current);

        SessionVerification v = savedVerification();
        assertEquals(VerificationStatus.ACCEPTED, v.getStatus());
        assertEquals(0.75, v.getScore(), EPS);
        assertEquals(THRESHOLD, v.getThreshold(), EPS);
        assertEquals(K, v.getEnrolledCount());
        verify(profiles, never()).save(any());
    }

    @Test
    void sessionFarFromProfileIsRejected() {
        givenProfile();
        // |8-2|/(2/3) = 9, |60-20|/(20/3) = 6 → 7.5
        UUID current = process(NAMES, 8, 60);

        service.verify(current);

        SessionVerification v = savedVerification();
        assertEquals(VerificationStatus.REJECTED, v.getStatus());
        assertEquals(7.5, v.getScore(), EPS);
    }

    @Test
    void scoreEqualToThresholdIsRejected() {
        givenProfile();
        // |4-2|/(2/3) = 3, |40-20|/(20/3) = 3 → 3.0
        UUID current = process(NAMES, 4, 40);

        service.verify(current);

        assertEquals(VerificationStatus.REJECTED, savedVerification().getStatus());
    }

    @Test
    void oneOffCountAfterConstantEnrollmentIsAccepted() {
        String[] names = {AbstractFeatureExtractor.PAUSE_COUNT, AbstractFeatureExtractor.DWELL_MEAN_MS};
        process(names, 1, 100);
        process(names, 1, 110);
        UUID third = process(names, 1, 90);
        service.verify(third);                  // profil: pauseCount mean 1, MAD 1e-6

        UUID fourth = process(names, 2, 100);   // tek bir fazladan duraklama
        service.verify(fourth);

        ArgumentCaptor<SessionVerification> captor = ArgumentCaptor.forClass(SessionVerification.class);
        verify(verifications, times(2)).save(captor.capture());
        SessionVerification v = captor.getAllValues().get(1);
        assertEquals(VerificationStatus.ACCEPTED, v.getStatus());
        // |2-1| / 1.0 = 1 ; dwell aynı → 0 → 0.5 (tabansız 500 000 olurdu)
        assertEquals(0.5, v.getScore(), EPS);
    }

    @Test
    void featureNameMismatchSkipsVerification() {
        givenProfile();
        UUID current = process(new String[]{"a", "c"}, 2, 20);

        service.verify(current);

        verify(verifications, never()).save(any());
        verify(profiles, never()).save(any());
    }

    @Test
    void alreadyVerifiedSessionIsSkipped() {
        UUID current = process(NAMES, 1, 10);
        when(verifications.existsById(current)).thenReturn(true);

        service.verify(current);

        verify(verifications, never()).save(any());
    }

    @Test
    void notProcessedSessionIsSkipped() {
        UUID current = session(SessionStatus.FAILED);

        service.verify(current);

        verify(verifications, never()).save(any());
    }

    @Test
    void getVerificationThrowsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(verifications.findById(id)).thenReturn(Optional.empty());

        assertThrows(VerificationNotFoundException.class, () -> service.getVerification(id));
    }

    // --- yardımcılar ------------------------------------------------------

    private void givenProfile() {
        ParticipantProfile profile = new ParticipantProfile(participantId, type, NAMES,
                new double[]{2, 20}, new double[]{2.0 / 3, 20.0 / 3},
                new UUID[]{UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()});
        storedProfile.set(profile);
    }

    private UUID process(String[] names, double... values) {
        UUID id = session(SessionStatus.PROCESSED);
        BehaviorVector vector = new BehaviorVector(id, names, values);
        processed.add(vector);
        when(vectors.findBySessionId(id)).thenReturn(Optional.of(vector));
        return id;
    }

    private UUID session(SessionStatus status) {
        UUID id = UUID.randomUUID();
        Participant participant = new Participant(participantId, true);
        Task task = mock(Task.class);
        when(task.getTaskType()).thenReturn(type);
        TaskSession session = mock(TaskSession.class);
        when(session.getStatus()).thenReturn(status);
        when(session.getParticipant()).thenReturn(participant);
        when(session.getTask()).thenReturn(task);
        when(sessions.findById(id)).thenReturn(Optional.of(session));
        return id;
    }

    private SessionVerification savedVerification() {
        ArgumentCaptor<SessionVerification> captor = ArgumentCaptor.forClass(SessionVerification.class);
        verify(verifications).save(captor.capture());
        return captor.getValue();
    }
}
