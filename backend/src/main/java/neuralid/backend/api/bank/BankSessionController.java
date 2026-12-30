package neuralid.backend.api.bank;

import jakarta.validation.Valid;
import neuralid.backend.service.bank.BankSessionService;
import neuralid.backend.service.bank.ProfileProgressService;
import neuralid.backend.service.bank.SegmentResult;
import neuralid.backend.service.bank.SegmentCompletionService;
import neuralid.backend.service.bank.StepUpService;
import neuralid.backend.service.risk.RiskService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bank-sessions/{bankSessionId}")
public class BankSessionController {

    private final BankSessionService bankSessionService;
    private final SegmentCompletionService completionService;
    private final StepUpService stepUpService;
    private final RiskService riskService;
    private final ProfileProgressService progressService;

    public BankSessionController(BankSessionService bankSessionService, SegmentCompletionService completionService,
                                 StepUpService stepUpService, RiskService riskService,
                                 ProfileProgressService progressService) {
        this.bankSessionService = bankSessionService;
        this.completionService = completionService;
        this.stepUpService = stepUpService;
        this.riskService = riskService;
        this.progressService = progressService;
    }

    @PostMapping("/segments")
    @ResponseStatus(HttpStatus.CREATED)
    public SegmentResponse startSegment(@PathVariable UUID bankSessionId,
                                        @Valid @RequestBody StartSegmentRequest request) {
        return SegmentResponse.of(bankSessionService.startSegment(bankSessionId, request.segment()));
    }

    // Özellik çıkarma, doğrulama ve risk bu istek içinde yapılır; son segmentse oturum tamamlanır ve cevap
    // hesabın profil ilerlemesini de taşır
    @PostMapping("/segments/{sessionId}/complete")
    public CompleteSegmentResponse completeSegment(@PathVariable UUID bankSessionId, @PathVariable UUID sessionId) {
        SegmentResult result = completionService.complete(bankSessionId, sessionId);
        return CompleteSegmentResponse.of(result,
                result.sessionCompleted() ? progressService.forSession(bankSessionId).orElse(null) : null);
    }

    // "Bitir": sıradaki tüm segmentler kapandıysa oturum COMPLETED; tekrar çağrı sorun değil. Cevapta hesabın
    // profil ilerlemesi (yalnızca hesap sahibi kendisiyse)
    @PostMapping("/finish")
    public FinishSessionResponse finish(@PathVariable UUID bankSessionId) {
        return new FinishSessionResponse(bankSessionService.finish(bankSessionId),
                progressService.forSession(bankSessionId).orElse(null));
    }

    // Simüle SMS kodu; yalnızca DEMO ve neuralbank.step-up.enabled=true
    @PostMapping("/step-up")
    @ResponseStatus(HttpStatus.CREATED)
    public StepUpResponse startStepUp(@PathVariable UUID bankSessionId) {
        return StepUpResponse.of(stepUpService.start(bankSessionId));
    }

    @PostMapping("/step-up/verify")
    public VerifyStepUpResponse verifyStepUp(@PathVariable UUID bankSessionId,
                                             @Valid @RequestBody VerifyStepUpRequest request) {
        stepUpService.verify(bankSessionId, request.challengeId(), request.code());
        return new VerifyStepUpResponse(true);
    }

    @GetMapping("/risk")
    public RiskStatusResponse risk(@PathVariable UUID bankSessionId) {
        return RiskStatusResponse.of(riskService.status(bankSessionId));
    }

    @PostMapping("/end")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void end(@PathVariable UUID bankSessionId) {
        bankSessionService.end(bankSessionId);
    }
}
