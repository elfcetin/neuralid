package neuralid.backend.api.bank;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * application.properties'teki ayarlarla (batarya boş: oturum yalnızca LOGIN; SMS kapalı) ve V7 sonrası
 * görevlerle. Ayrı {@value #SCHEMA} şemasında; geliştirme verisine dokunmaz.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/${DB_NAME}?currentSchema=" + BatteryDefaultsIntegrationTest.SCHEMA,
        "spring.flyway.default-schema=" + BatteryDefaultsIntegrationTest.SCHEMA,
        "spring.flyway.schemas=" + BatteryDefaultsIntegrationTest.SCHEMA,
        "spring.flyway.clean-disabled=false"
})
@AutoConfigureMockMvc
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BatteryDefaultsIntegrationTest {

    static final String SCHEMA = "battery_defaults_test";

    private static final String PASSWORD = "demo-şifre-1";
    private static final AtomicInteger CODES = new AtomicInteger();

    @TestConfiguration
    static class CleanSchema {
        @Bean
        FlywayMigrationStrategy cleanTestSchema() {
            return flyway -> {
                assertEquals(List.of(SCHEMA), List.of(flyway.getConfiguration().getSchemas()));
                flyway.clean();
                flyway.migrate();
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @AfterAll
    void dropSchema() {
        jdbc.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
    }

    @Test
    void migrationLeavesOnlyLoginActiveAndKeepsLegacyRows() {
        assertEquals(List.of("LOGIN"), jdbc.queryForList(
                "SELECT task_type FROM task WHERE active AND task_type IN ('LOGIN', 'DASHBOARD', 'TRANSFER')",
                String.class));
        // Eski satırlar silinmez, yalnızca pasif
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM task WHERE NOT active AND task_type IN ('DASHBOARD', 'TRANSFER')", Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version = '7' AND success", Integer.class));
    }

    @Test
    void emptyBatteryCompletesTheSessionAfterLogin() throws Exception {
        String owner = register();
        JsonNode login = login(owner, "COLLECTION");
        assertEquals("[]", login.path("tests").toString());
        assertEquals(false, login.path("stepUpEnabled").asBoolean());
        String bank = login.path("bankSessionId").asString();

        complete(bank, login.path("loginSegment").path("sessionId").asString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("ALLOW"))
                .andExpect(jsonPath("$.nextSegment").isEmpty())
                .andExpect(jsonPath("$.sessionCompleted").value(true));

        assertEquals("COMPLETED", jdbc.queryForObject(
                "SELECT status FROM bank_session WHERE bank_session_id = ?", String.class, UUID.fromString(bank)));
    }

    // Arayüz akışı: giriş → boş test listesi → "Bitir". İki modda da oturum COMPLETED olur ve admin panelinde
    // "Tamamlandı" görünür; COLLECTION girişi profile sayılır.
    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION", "DEMO"})
    void emptyBatteryLoginThenFinishCompletesTheSession(String mode) throws Exception {
        JsonNode login = login(register(), mode);
        String bank = login.path("bankSessionId").asString();
        String segment = login.path("loginSegment").path("sessionId").asString();

        // LOGIN gönderilmeden Bitir oturumu kapatmaz
        expectError(finish(bank), 409, "SESSION_NOT_FINISHED");
        assertEquals("ACTIVE", statusOf(bank));

        ResultActions completed = complete(bank, segment).andExpect(status().isOk())
                .andExpect(jsonPath("$.nextSegment").isEmpty())
                .andExpect(jsonPath("$.sessionCompleted").value(true));
        if (mode.equals("COLLECTION")) {
            completed.andExpect(jsonPath("$.profileStatus").value("ENROLLING"))
                    .andExpect(jsonPath("$.enrolledCount").value(1));
        }

        finish(bank).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        finish(bank).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED")); // tekrar sorun değil
        // Sekme kapanışı tamamlanmış oturumu değiştirmez
        mockMvc.perform(post("/api/v1/bank-sessions/{b}/end", bank)).andExpect(status().isNoContent());

        assertEquals("COMPLETED", statusOf(bank));
        assertNotNull(jdbc.queryForObject("SELECT ended_at FROM bank_session WHERE bank_session_id = ?",
                Object.class, UUID.fromString(bank)));
        mockMvc.perform(get("/api/v1/admin/sessions/{b}", bank).header("X-Admin-Token", "neuralbank-demo-admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.status").value("COMPLETED"))
                .andExpect(jsonPath("$.session.mode").value(mode))
                .andExpect(jsonPath("$.segments[0].segment").value("LOGIN"))
                .andExpect(jsonPath("$.segments[0].status").value("PROCESSED"));
    }

    @Test
    void finishDoesNotCompleteAnAbandonedLogin() throws Exception {
        String bank = login(register(), "COLLECTION").path("bankSessionId").asString();
        mockMvc.perform(post("/api/v1/bank-sessions/{b}/end", bank)).andExpect(status().isNoContent());

        expectError(finish(bank), 409, "SESSION_NOT_FINISHED");
        assertEquals("ABANDONED", statusOf(bank));
        expectError(finish(UUID.randomUUID().toString()), 404, "BANK_SESSION_NOT_FOUND");
    }

    @Test
    void oldBankSegmentsCanNoLongerBeOpened() throws Exception {
        String bank = login(register(), "COLLECTION").path("bankSessionId").asString();
        for (String segment : List.of("DASHBOARD", "TRANSFER", "LOGIN")) {
            expectError(postJson("/api/v1/bank-sessions/" + bank + "/segments", "{\"segment\":\"" + segment + "\"}"),
                    400, "VALIDATION");
        }
    }

    @Test
    void demoVerdictIsTheLoginDecisionAndSmsIsDisabled() throws Exception {
        JsonNode login = login(register(), "DEMO");
        String bank = login.path("bankSessionId").asString();
        String segment = login.path("loginSegment").path("sessionId").asString();
        // Şifre yapıştırma 350 + tereddüt 150 = 500
        postJson("/api/v1/logs/sync", """
                {"sessionID":"%s","events":[
                {"eventType":"FOCUS","timestamp":1000,"value":"password","sequenceNo":0},
                {"eventType":"KEYSTROKE","timestamp":7000,"value":"LETTER","sequenceNo":1},
                {"eventType":"PASTE","timestamp":7300,"value":"password:12","sequenceNo":2}]}""".formatted(segment))
                .andExpect(status().isAccepted());

        complete(bank, segment)
                .andExpect(jsonPath("$.action").value("STEP_UP"))
                .andExpect(jsonPath("$.risk.score").value(500))
                .andExpect(jsonPath("$.sessionCompleted").value(true));
        mockMvc.perform(get("/api/v1/bank-sessions/{b}/risk", bank))
                .andExpect(jsonPath("$.action").value("STEP_UP"));

        expectError(mockMvc.perform(post("/api/v1/bank-sessions/{b}/step-up", bank)), 409, "STEP_UP_DISABLED");
        expectError(postJson("/api/v1/bank-sessions/" + bank + "/step-up/verify",
                "{\"challengeId\":\"" + UUID.randomUUID() + "\",\"code\":\"123456\"}"), 409, "STEP_UP_DISABLED");
    }

    private String register() throws Exception {
        String code = "D" + CODES.incrementAndGet() + "-X";
        postJson("/api/v1/auth/register", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true}"""
                .formatted(code, PASSWORD, code)).andExpect(status().isCreated());
        return code;
    }

    private JsonNode login(String code, String mode) throws Exception {
        return json.readTree(postJson("/api/v1/auth/login", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true,"mode":"%s"}"""
                .formatted(code, PASSWORD, code, mode))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private ResultActions complete(String bank, String segment) throws Exception {
        return mockMvc.perform(post("/api/v1/bank-sessions/{b}/segments/{s}/complete", bank, segment));
    }

    private ResultActions finish(String bank) throws Exception {
        return mockMvc.perform(post("/api/v1/bank-sessions/{b}/finish", bank));
    }

    private String statusOf(String bank) {
        return jdbc.queryForObject("SELECT status FROM bank_session WHERE bank_session_id = ?", String.class,
                UUID.fromString(bank));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }
}
