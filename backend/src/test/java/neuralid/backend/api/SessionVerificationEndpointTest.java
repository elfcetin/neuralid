package neuralid.backend.api;

import neuralid.backend.db.SessionVerification;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.SessionService;
import neuralid.backend.service.verification.VerificationNotFoundException;
import neuralid.backend.service.verification.VerificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SessionController.class)
class SessionVerificationEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SessionService sessionService;

    @MockitoBean
    private VerificationService verificationService;

    @Test
    void returns404InErrorFormatWhenNotVerifiedYet() throws Exception {
        UUID id = UUID.randomUUID();
        when(verificationService.getVerification(id)).thenThrow(new VerificationNotFoundException(id));

        mockMvc.perform(get("/api/v1/sessions/{id}/verification", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Verification not available for session: " + id));
    }

    @Test
    void returnsEnrollingWithNullScore() throws Exception {
        UUID id = UUID.randomUUID();
        when(verificationService.getVerification(id))
                .thenReturn(SessionVerification.enrolling(id, UUID.randomUUID(), TaskType.LOGIC, 2));
        when(verificationService.getEnrollSessions(TaskType.LOGIC)).thenReturn(6);

        mockMvc.perform(get("/api/v1/sessions/{id}/verification", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENROLLING"))
                .andExpect(jsonPath("$.enrolledCount").value(2))
                .andExpect(jsonPath("$.requiredSessions").value(6))
                .andExpect(jsonPath("$.score").isEmpty())
                .andExpect(jsonPath("$.threshold").isEmpty());
    }

    @Test
    void returnsVerifiedResult() throws Exception {
        UUID id = UUID.randomUUID();
        when(verificationService.getVerification(id))
                .thenReturn(SessionVerification.verified(id, UUID.randomUUID(), TaskType.MATH, 3, 1.25, 3.0));
        when(verificationService.getEnrollSessions(TaskType.MATH)).thenReturn(6);

        mockMvc.perform(get("/api/v1/sessions/{id}/verification", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.enrolledCount").value(3))
                .andExpect(jsonPath("$.requiredSessions").value(6))
                .andExpect(jsonPath("$.score").value(1.25))
                .andExpect(jsonPath("$.threshold").value(3.0));
    }

    @Test
    void invalidUuidIs400() throws Exception {
        mockMvc.perform(get("/api/v1/sessions/not-a-uuid/verification"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }
}
