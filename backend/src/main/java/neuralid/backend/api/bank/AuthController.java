package neuralid.backend.api.bank;

import neuralid.backend.db.TaskSession;
import neuralid.backend.service.bank.AuthService;
import neuralid.backend.service.bank.BatteryPlan;
import neuralid.backend.service.bank.ParticipantIds;
import neuralid.backend.service.bank.StepUpProperties;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

    public AuthController(AuthService authService, BatteryPlan plan, StepUpProperties stepUp) {
        this.authService = authService;
        this.plan = plan;
        this.stepUp = stepUp;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@RequestBody RegisterRequest request) {
        UUID participantId = authService.register(
                request.username(), request.password(), request.actorCode(), request.consentGiven());
        return new RegisterResponse(participantId, ParticipantIds.normalize(request.username()));
    }

    @PostMapping("/login")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse login(@RequestBody LoginRequest request) {
        TaskSession segment = authService.login(
                request.username(), request.password(), request.actorCode(), request.consentGiven(), request.mode());
        return new LoginResponse(segment.getBankSessionId(), SegmentResponse.of(segment), plan.tests(),
                stepUp.enabled());
    }
}
