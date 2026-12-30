package neuralid.backend.service.bank;

import neuralid.backend.db.BankAccount;
import neuralid.backend.db.BankAccountRepository;
import neuralid.backend.db.BankSession;
import neuralid.backend.db.BankSessionRepository;
import neuralid.backend.db.ContentLanguage;
import neuralid.backend.db.Task;
import neuralid.backend.db.TaskRepository;
import neuralid.backend.db.TaskSession;
import neuralid.backend.db.TaskSessionRepository;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.verification.VerificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Oturum sonunda (finish ya da son segmentin cevabı) hesabın profil ilerlemesi. Gizlilik: yalnızca oturumun
 * kendi hesabı ve yalnızca hesap sahibi klavyedeyse (actor = account) döner; başkasının hesabına giren kişiye
 * (saldırgan rolü) hesabın bilgisi verilmez. Demo oturumunda da gösterilir ama demo sayılmaz.
 *
 * <p>Test bazında sayım {@link VerificationService#enrollmentCount} (profil kuralı). Oturum sayısı atlanamayan
 * testlerin ({@link BatteryPlan#SKIPPABLE} dışındakiler) en azıdır: profil bunların hepsi kurulunca hazırdır.
 */
@Service
public class ProfileProgressService {

    private final BankSessionRepository bankSessionRepository;
    private final BankAccountRepository accountRepository;
    private final TaskRepository taskRepository;
    private final TaskSessionRepository taskSessionRepository;
    private final VerificationService verificationService;
    private final BatteryPlan plan;

    public ProfileProgressService(BankSessionRepository bankSessionRepository,
                                  BankAccountRepository accountRepository,
                                  TaskRepository taskRepository,
                                  TaskSessionRepository taskSessionRepository,
                                  VerificationService verificationService,
                                  BatteryPlan plan) {
        this.bankSessionRepository = bankSessionRepository;
        this.accountRepository = accountRepository;
        this.taskRepository = taskRepository;
        this.taskSessionRepository = taskSessionRepository;
        this.verificationService = verificationService;
        this.plan = plan;
    }

    // Oturum yoksa ya da klavyedeki kişi hesap sahibi değilse boş
    @Transactional(readOnly = true)
    public Optional<ProfileProgress> forSession(UUID bankSessionId) {
        BankSession session = bankSessionRepository.findById(bankSessionId).orElse(null);
        if (session == null || !Objects.equals(session.getAccountId(), session.getActorId())) {
            return Optional.empty();
        }
        UUID accountId = session.getAccountId();
        ContentLanguage language = accountRepository.findById(accountId)
                .map(BankAccount::getLanguage).orElse(ContentLanguage.TR);
        int required = verificationService.getEnrollSessions();

        Map<TaskType, VerificationService.EnrollmentCount> counts = new LinkedHashMap<>();
        for (TaskType test : plan.segments()) {
            UUID taskId = taskRepository.findActive(test, language).map(Task::getTaskId).orElse(null);
            counts.put(test, taskId == null ? new VerificationService.EnrollmentCount(0, null)
                    : verificationService.enrollmentCount(accountId, test, taskId));
        }

        List<TaskType> mandatory = plan.segments().stream().filter(t -> !BatteryPlan.SKIPPABLE.contains(t)).toList();
        int completed = mandatory.stream().mapToInt(t -> counts.get(t).done()).min().orElse(0);
        int leading = mandatory.stream().mapToInt(t -> counts.get(t).done()).max().orElse(0);
        boolean ready = completed >= required;
        // Profil bu oturumla tamamlandı: hazır ve bir zorunlu testin profilini tamamlayan oturum bu oturumda
        boolean completedNow = ready && mandatory.stream()
                .map(t -> counts.get(t).closingSessionId())
                .filter(Objects::nonNull)
                .map(taskSessionRepository::findById)
                .flatMap(Optional::stream)
                .map(TaskSession::getBankSessionId)
                .anyMatch(bankSessionId::equals);

        // Geride kalan test: en ileri zorunlu testten az oturumu olan (ör. bir oturumda atlanan Stroop)
        List<ProfileProgress.TestProgress> incomplete = new ArrayList<>();
        counts.forEach((test, count) -> {
            if (count.done() < leading) {
                boolean skipped = session.isStroopSkipped() && BatteryPlan.SKIPPABLE.contains(test);
                incomplete.add(new ProfileProgress.TestProgress(test, count.done(), skipped));
            }
        });
        return Optional.of(new ProfileProgress(Math.min(completed, required), required, ready, completedNow,
                List.copyOf(incomplete)));
    }
}
