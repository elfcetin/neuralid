package neuralid.backend.api.bank;

import jakarta.validation.Valid;
import neuralid.backend.db.TransferStatus;
import neuralid.backend.service.bank.BankSessionService;
import neuralid.backend.service.bank.SegmentCompletionService;
import org.springframework.http.HttpStatus;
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

    public BankSessionController(BankSessionService bankSessionService, SegmentCompletionService completionService) {
        this.bankSessionService = bankSessionService;
        this.completionService = completionService;
    }

    @PostMapping("/segments")
    @ResponseStatus(HttpStatus.CREATED)
    public SegmentResponse startSegment(@PathVariable UUID bankSessionId,
                                        @Valid @RequestBody StartSegmentRequest request) {
        return SegmentResponse.of(bankSessionService.startSegment(bankSessionId, request.segment()));
    }

    // Özellik çıkarma ve doğrulama bu istek içinde yapılır
    @PostMapping("/segments/{sessionId}/complete")
    public CompleteSegmentResponse completeSegment(@PathVariable UUID bankSessionId, @PathVariable UUID sessionId) {
        return CompleteSegmentResponse.of(completionService.complete(bankSessionId, sessionId));
    }

    @PostMapping("/transfer")
    public TransferResponse transfer(@PathVariable UUID bankSessionId, @Valid @RequestBody TransferRequest request) {
        completionService.completeTransfer(bankSessionId, request.sessionId());
        return new TransferResponse(TransferStatus.COMPLETED, RiskAction.ALLOW, null);
    }

    @PostMapping("/end")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void end(@PathVariable UUID bankSessionId) {
        bankSessionService.end(bankSessionId);
    }
}
