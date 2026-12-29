package neuralid.backend.service.verification;

import neuralid.backend.db.BehaviorVector;
import neuralid.backend.db.BehaviorVectorRepository;
import neuralid.backend.db.ParticipantProfile;
import neuralid.backend.db.ParticipantProfileRepository;
import neuralid.backend.db.ParticipantRepository;
import neuralid.backend.db.SessionStatus;
import neuralid.backend.db.SessionVerification;
import neuralid.backend.db.SessionVerificationRepository;
import neuralid.backend.db.TaskSession;
import neuralid.backend.db.TaskSessionRepository;
import neuralid.backend.db.TaskType;
import neuralid.backend.db.VerificationStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class VerificationService {

    private static final Logger log = LoggerFactory.getLogger(VerificationService.class);

    private final TaskSessionRepository taskSessionRepository;
    private final ParticipantRepository participantRepository;
    private final BehaviorVectorRepository behaviorVectorRepository;
    private final ParticipantProfileRepository profileRepository;
    private final SessionVerificationRepository verificationRepository;
    private final int enrollSessions;
    private final double threshold;
    private final ParagraphWeights paragraphWeights;
    private final int minProfileValues;
    private final int shrinkageSessions;
    private final boolean shrinkageRealOnly;

    public VerificationService(TaskSessionRepository taskSessionRepository,
                               ParticipantRepository participantRepository,
                               BehaviorVectorRepository behaviorVectorRepository,
                               ParticipantProfileRepository profileRepository,
                               SessionVerificationRepository verificationRepository,
                               @Value("${neuralid.verification.enroll-sessions:5}") int enrollSessions,
                               @Value("${neuralid.verification.threshold:3.0}") double threshold,
                               ParagraphWeights paragraphWeights,
                               @Value("${neuralid.verification.min-profile-values:3}") int minProfileValues,
                               @Value("${neuralid.verification.shrinkage-sessions:0}") int shrinkageSessions,
                               @Value("${neuralid.verification.shrinkage-real-only:true}") boolean shrinkageRealOnly) {
        if (enrollSessions < 1) {
            throw new IllegalArgumentException("neuralid.verification.enroll-sessions must be at least 1");
        }
        this.taskSessionRepository = taskSessionRepository;
        this.participantRepository = participantRepository;
        this.behaviorVectorRepository = behaviorVectorRepository;
        this.profileRepository = profileRepository;
        this.verificationRepository = verificationRepository;
        this.enrollSessions = enrollSessions;
        this.threshold = threshold;
        this.paragraphWeights = paragraphWeights;
        this.minProfileValues = Math.max(1, minProfileValues);
        this.shrinkageSessions = Math.max(0, shrinkageSessions);
        this.shrinkageRealOnly = shrinkageRealOnly;
    }

    /**
     * Gölge mod (kritik anomali) için girdi: oturumun vektörü ve profili kuran oturumların vektörleri. Profil yoksa
     * ya da adlar uyuşmuyorsa boş.
     */
    public record ProfileSamples(TaskType taskType, String[] names, double[] x, List<double[]> samples,
                                 double[] populationMads, int shrinkageSessions, int minProfileValues) {
    }

    @Transactional(readOnly = true)
    public Optional<ProfileSamples> profileSamples(UUID sessionId) {
        SessionVerification v = verificationRepository.findById(sessionId).orElse(null);
        BehaviorVector vector = behaviorVectorRepository.findBySessionId(sessionId).orElse(null);
        if (v == null || vector == null) {
            return Optional.empty();
        }
        ParticipantProfile profile = profileRepository
                .findById(new ParticipantProfile.Key(v.getParticipantId(), v.getTaskType())).orElse(null);
        if (profile == null || !Arrays.equals(profile.getFeatureNames(), vector.getFeatureNames())) {
            return Optional.empty();
        }
        List<double[]> samples = Arrays.stream(profile.getSessionIds())
                .map(id -> behaviorVectorRepository.findBySessionId(id).map(BehaviorVector::getFeatures).orElse(null))
                .filter(java.util.Objects::nonNull)
                .filter(f -> f.length == vector.getFeatureNames().length)
                .toList();
        return Optional.of(new ProfileSamples(v.getTaskType(), vector.getFeatureNames(), vector.getFeatures(),
                samples, populationMads(profile), shrinkageSessions, minProfileValues));
    }

    /**
     * Skorda kullanılan sapma: profilin MAD'i, shrinkage açıksa ({@code neuralid.verification.shrinkage-sessions}
     * > 0) diğer kişilerin aynı görevdeki profillerinin MAD medyanıyla harmanlanmış hâli.
     */
    double[] scoringMads(ParticipantProfile profile) {
        return ScaledManhattan.shrink(profile.getMads(), populationMads(profile), profile.getSessionIds().length,
                shrinkageSessions);
    }

    // Diğer kişilerin (aynı görev ve özellik adları; real-only ise sentetik olmayan) profil MAD'lerinin medyanı;
    // shrinkage kapalıysa ya da başka profil yoksa null
    private double[] populationMads(ParticipantProfile profile) {
        if (shrinkageSessions <= 0) {
            return null;
        }
        List<double[]> others = profileRepository.findAll().stream()
                .filter(p -> p.getTaskType() == profile.getTaskType())
                .filter(p -> !p.getParticipantId().equals(profile.getParticipantId()))
                .filter(p -> Arrays.equals(p.getFeatureNames(), profile.getFeatureNames()))
                .filter(p -> !shrinkageRealOnly
                        || !participantRepository.findSynthetic(p.getParticipantId()).orElse(false))
                .map(p -> {
                    double[] mads = p.getMads();
                    double[] means = p.getMeans();
                    for (int i = 0; i < mads.length; i++) {
                        if (Double.isNaN(means[i])) {
                            mads[i] = Double.NaN;
                        }
                    }
                    return mads;
                })
                .toList();
        if (others.isEmpty()) {
            return null;
        }
        double[] result = new double[profile.getFeatureNames().length];
        for (int i = 0; i < result.length; i++) {
            final int k = i;
            double[] col = others.stream().mapToDouble(m -> m[k]).filter(d -> !Double.isNaN(d)).sorted().toArray();
            result[i] = col.length == 0 ? Double.NaN
                    : col.length % 2 == 1 ? col[col.length / 2] : (col[col.length / 2 - 1] + col[col.length / 2]) / 2;
        }
        return result;
    }

    public int getEnrollSessions() {
        return enrollSessions;
    }

    public double getThreshold() {
        return threshold;
    }

    public ParagraphWeights getParagraphWeights() {
        return paragraphWeights;
    }

    /**
     * PROCESSED oturumu katılımcının o görev tipindeki profiline göre değerlendirir ve
     * session_verification'a yazar. Profil yoksa oturum kayıt (ENROLLING) sayılır; K'ya ulaşınca
     * ilk K oturumdan profil oluşturulur. Profile yalnızca hesap sahibinin COLLECTION modundaki
     * oturumları girer ({@link BehaviorVectorRepository#findForParticipant}); saldırgan ve demo
     * oturumları profil varsa skorlanır, yoksa ENROLLING yazılır ama sayılmaz. Oturum zaten değerlendirildiyse hiçbir şey yapmaz.
     */
    @Transactional
    public void verify(UUID sessionId) {
        TaskSession session = taskSessionRepository.findById(sessionId).orElse(null);
        if (session == null || session.getStatus() != SessionStatus.PROCESSED) {
            log.info("Skipping verification for session {}: not PROCESSED", sessionId);
            return;
        }
        UUID participantId = session.getParticipant().getParticipantId();
        TaskType taskType = session.getTask().getTaskType();

        // Aynı katılımcının oturumları burada sıraya girer (profil iki kez oluşturulmasın).
        participantRepository.findByIdForUpdate(participantId);

        if (verificationRepository.existsById(sessionId)) {
            log.info("Session {} already verified, skipping", sessionId);
            return;
        }
        Optional<BehaviorVector> vectorOpt = behaviorVectorRepository.findBySessionId(sessionId);
        if (vectorOpt.isEmpty()) {
            log.warn("Skipping verification for session {}: no behavior vector", sessionId);
            return;
        }
        BehaviorVector vector = vectorOpt.get();
        String[] names = vector.getFeatureNames();

        ParticipantProfile profile = profileRepository
                .findById(new ParticipantProfile.Key(participantId, taskType))
                .orElse(null);

        // Eskimiş profil: görevin güncel sürümündeki (aktif task) oturum, profilin kurulduğu sürümden farklı bir
        // task satırında (ör. paragraf metni değişti, V10; testler kısaldı, V13) ya da özellik adları farklı.
        // Profil kullanılmaz; yeni sürümün oturumlarıyla yeniden kayıt başlar; K oturumda eskisi silinip yeni
        // profil yazılır (profil değişmez bir kayıttır, oturumlardan türetilir; eski sürümün oturumları yerinde
        // kalır). Eski sürümün (pasif task) oturumları yeniden işlenirse başka sürümün profiline göre
        // skorlanmaz.
        UUID taskId = session.getTask().getTaskId();
        ParticipantProfile stale = null;
        if (profile != null && session.getTask().isActive()
                && (!Arrays.equals(profile.getFeatureNames(), names) || !builtOn(profile, taskId))) {
            log.info("Stale {} profile for participant {}: task version or feature names changed, re-enrolling",
                    taskType, participantId);
            stale = profile;
            profile = null;
        }
        if (profile != null && !session.getTask().isActive() && !builtOn(profile, taskId)) {
            log.info("Skipping verification for session {}: older {} version than the profile", sessionId, taskType);
            return;
        }

        if (profile == null) {
            List<BehaviorVector> enrolled = behaviorVectorRepository
                    .findForParticipant(participantId, taskId, SessionStatus.PROCESSED).stream()
                    .filter(v -> Arrays.equals(v.getFeatureNames(), names))
                    .toList();

            if (enrolled.size() < enrollSessions) {
                verificationRepository.save(
                        SessionVerification.enrolling(sessionId, participantId, taskType, enrolled.size()));
                log.debug("Session {} enrolling ({}/{}) for participant {} {}",
                        sessionId, enrolled.size(), enrollSessions, participantId, taskType);
                return;
            }

            List<BehaviorVector> first = enrolled.subList(0, enrollSessions);
            if (stale != null) {
                profileRepository.delete(stale);
                profileRepository.flush();
                log.info("Replacing stale {} profile for participant {}", taskType, participantId);
            }
            profile = profileRepository.save(buildProfile(participantId, taskType, names, first));
            log.info("Created {} profile for participant {} from {} sessions", taskType, participantId, enrollSessions);

            boolean partOfProfile = first.stream().anyMatch(v -> v.getSessionId().equals(sessionId));
            if (partOfProfile) {
                verificationRepository.save(
                        SessionVerification.enrolling(sessionId, participantId, taskType, enrollSessions));
                return;
            }
            // Profil yokken K'dan fazla oturum birikmişse (ör. K sonradan düşürüldü) bu oturum
            // profile girmez; aşağıda yeni profile göre doğrulanır.
        }

        if (!Arrays.equals(profile.getFeatureNames(), names)) {
            log.warn("Skipping verification for session {}: feature names {} do not match {} profile of participant {} ({})",
                    sessionId, Arrays.toString(names), taskType, participantId, Arrays.toString(profile.getFeatureNames()));
            return;
        }

        double score = ScaledManhattan.score(taskType, names, vector.getFeatures(), profile.getMeans(),
                scoringMads(profile), paragraphWeights);
        SessionVerification result = SessionVerification.verified(
                sessionId, participantId, taskType, profile.getSessionIds().length, score, threshold);
        verificationRepository.save(result);
        log.debug("Session {} verified: score {} threshold {} → {}", sessionId, score, threshold, result.getStatus());
    }

    /**
     * Daha önce değerlendirilmiş oturumu güncel skor formülü ve eşikle yeniden skorlar (backfill);
     * değerlendirilmemişse {@link #verify}. Profil ve kayıt (ENROLLING) oturumları değişmez, bu yüzden
     * tekrar çağrı aynı sonucu verir.
     */
    @Transactional
    public void rescore(UUID sessionId) {
        verify(sessionId);
        SessionVerification verification = verificationRepository.findById(sessionId).orElse(null);
        if (verification == null || verification.getStatus() == VerificationStatus.ENROLLING) {
            return;
        }
        verification.rescore(ScaledManhattan.score(getContributions(sessionId)), threshold);
    }

    // Skorlanmış oturumda her özelliğin profile göre katkısı
    @Transactional(readOnly = true)
    public List<ScaledManhattan.Contribution> getContributions(UUID sessionId) {
        SessionVerification v = getVerification(sessionId);
        BehaviorVector vector = behaviorVectorRepository.findBySessionId(sessionId).orElseThrow();
        ParticipantProfile profile = profileRepository
                .findById(new ParticipantProfile.Key(v.getParticipantId(), v.getTaskType())).orElseThrow();
        if (!Arrays.equals(profile.getFeatureNames(), vector.getFeatureNames())) {
            throw new IllegalStateException("Feature names do not match the profile: " + sessionId);
        }
        return ScaledManhattan.contributions(v.getTaskType(), vector.getFeatureNames(), vector.getFeatures(),
                profile.getMeans(), scoringMads(profile), paragraphWeights);
    }

    @Transactional(readOnly = true)
    public SessionVerification getVerification(UUID sessionId) {
        return verificationRepository.findById(sessionId)
                .orElseThrow(() -> new VerificationNotFoundException(sessionId));
    }

    /**
     * Profil ilerlemesi için tek görev: {@link #verify} ile aynı kural. Görevin güncel sürümüne (activeTaskId)
     * göre geçerli profil varsa {@code done = enrollSessions} ve {@code closingSessionId} profili tamamlayan
     * (K'nıncı) oturum; yoksa profile girecek oturum sayısı (hesap sahibinin COLLECTION oturumları, PROCESSED,
     * en son oturumun özellik adlarıyla aynı adlar), en fazla K.
     */
    public record EnrollmentCount(int done, UUID closingSessionId) {
    }

    @Transactional(readOnly = true)
    public EnrollmentCount enrollmentCount(UUID participantId, TaskType taskType, UUID activeTaskId) {
        List<BehaviorVector> vectors = behaviorVectorRepository
                .findForParticipant(participantId, activeTaskId, SessionStatus.PROCESSED);
        String[] latestNames = vectors.isEmpty() ? null : vectors.get(vectors.size() - 1).getFeatureNames();
        ParticipantProfile profile = profileRepository
                .findById(new ParticipantProfile.Key(participantId, taskType)).orElse(null);
        if (profile != null && builtOn(profile, activeTaskId)
                && (latestNames == null || Arrays.equals(profile.getFeatureNames(), latestNames))) {
            UUID[] ids = profile.getSessionIds();
            return new EnrollmentCount(enrollSessions, ids == null || ids.length == 0 ? null : ids[ids.length - 1]);
        }
        if (latestNames == null) {
            return new EnrollmentCount(0, null);
        }
        long matching = vectors.stream().filter(v -> Arrays.equals(v.getFeatureNames(), latestNames)).count();
        return new EnrollmentCount((int) Math.min(matching, enrollSessions), null);
    }

    // Profil bu görev sürümünün (task satırı) oturumlarından mı kuruldu? İlk oturumunun task'ına bakılır
    // (profilin oturumları hep aynı sürümdendir); bilinmiyorsa evet sayılır.
    private boolean builtOn(ParticipantProfile profile, UUID taskId) {
        UUID[] sessionIds = profile.getSessionIds();
        if (taskId == null || sessionIds == null || sessionIds.length == 0) {
            return true;
        }
        return taskSessionRepository.findTaskIdBySessionId(sessionIds[0]).map(taskId::equals).orElse(true);
    }

    private ParticipantProfile buildProfile(UUID participantId, TaskType taskType, String[] names,
                                            List<BehaviorVector> vectors) {
        ScaledManhattan.Stats stats = ScaledManhattan.fit(vectors.stream().map(BehaviorVector::getFeatures).toList(),
                minProfileValues);
        UUID[] sessionIds = vectors.stream().map(BehaviorVector::getSessionId).toArray(UUID[]::new);
        return new ParticipantProfile(participantId, taskType, names, stats.means(), stats.mads(), sessionIds);
    }
}
