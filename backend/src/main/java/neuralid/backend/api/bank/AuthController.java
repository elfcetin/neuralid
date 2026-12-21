package neuralid.backend.api.bank;

import neuralid.backend.db.ContentLanguage;
import neuralid.backend.config.AdminToken;
import neuralid.backend.db.TaskSession;
import neuralid.backend.service.bank.BankError;
import neuralid.backend.service.bank.BankException;
import neuralid.backend.service.bank.AuthService;
import neuralid.backend.service.bank.BatteryPlan;
import neuralid.backend.service.bank.ParticipantIds;
import neuralid.backend.service.bank.StepUpProperties;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final BatteryPlan plan;
    private final StepUpProperties stepUp;
    private final AdminToken adminToken;

    public AuthController(AuthService authService, BatteryPlan plan, StepUpProperties stepUp, AdminToken adminToken) {
        this.authService = authService;
        this.plan = plan;
        this.stepUp = stepUp;
        this.adminToken = adminToken;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@RequestBody RegisterRequest request,
                                     @RequestHeader(value = AdminToken.HEADER, required = false) String token) {
        // Sentetik katılımcıyı yalnızca analist anahtarı olan üreteç açabilir; normal kayıtta alan yok
        boolean synthetic = Boolean.TRUE.equals(request.synthetic());
        if (synthetic && !adminToken.matches(token)) {
            throw new BankException(BankError.SYNTHETIC_FORBIDDEN,
                    "synthetic participants require a valid " + AdminToken.HEADER);
        }
        UUID participantId = authService.register(request.username(), request.password(), request.actorCode(),
                request.consentGiven(), synthetic, ContentLanguage.from(request.language()));
        return new RegisterResponse(participantId, ParticipantIds.normalize(request.username()));
    }

    @PostMapping("/login")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse login(@RequestBody LoginRequest request) {
        boolean skipStroop = Boolean.TRUE.equals(request.skipStroop());
        TaskSession segment = authService.login(request.username(), request.password(), request.actorCode(),
                request.consentGiven(), request.mode(), skipStroop);
        return new LoginResponse(segment.getBankSessionId(), SegmentResponse.of(segment), plan.tests(skipStroop),
                stepUp.enabled(), skipStroop);
    }
}
