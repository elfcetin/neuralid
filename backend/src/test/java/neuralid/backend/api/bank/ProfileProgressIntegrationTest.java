package neuralid.backend.api.bank;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Oturum sonundaki profil ilerlemesi (finish ve son segmentin cevabı): yalnızca hesap sahibinin kendi
 * COLLECTION oturumları sayılır, 5 oturumda profil oluşur, atlanan Stroop ayrıca bildirilir, demo ve
 * başkasının oturumu sayılmaz, başkasına hesabın bilgisi dönmez.
 *
 * <p>Batarya DASHBOARD → STROOP (StroopSkipIntegrationTest gibi: DASHBOARD olaysız da işlenir). Ayrı
 * {@value #SCHEMA} şemasında; sonunda silinir.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=${neuralid.test.jdbc-url}?currentSchema=" + ProfileProgressIntegrationTest.SCHEMA,
        "spring.flyway.default-schema=" + ProfileProgressIntegrationTest.SCHEMA,
        "spring.flyway.schemas=" + ProfileProgressIntegrationTest.SCHEMA,
        "spring.flyway.clean-disabled=false",
        "neuralid.verification.enroll-sessions=5",
        "neuralbank.battery.tests=DASHBOARD,STROOP",
        "neuralbank.risk.weights.LOGIN=0.5",
        "neuralbank.risk.weights.DASHBOARD=0.3",
        "neuralbank.risk.weights.STROOP=0.2",
        "neuralbank.risk.weights.PARAGRAPH=0",
        "neuralbank.risk.weights.MOUSE_TARGET=0",
        "neuralbank.risk.weights.MOUSE_SLIDER=0",
        "neuralbank.risk.weights.MOUSE_TRACE=0",
        "neuralbank.risk.weights.DIGIT_CODE=0"
})
@AutoConfigureMockMvc
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ProfileProgressIntegrationTest {

    static final String SCHEMA = "profile_progress_test";

    private static final String PASSWORD = "demo-sifre-12";
    private static final AtomicInteger CODES = new AtomicInteger();

    @TestConfiguration
    static class CleanSchema {
        @Bean
        FlywayMigrationStrategy cleanTestSchema() {
            return flyway -> {
                assertEquals(List.of(SCHEMA), List.of(flyway.getConfiguration().getSchemas()));
                flyway.clean();
                flyway.migrate();
                new JdbcTemplate(flyway.getConfiguration().getDataSource()).update(
                        "UPDATE " + SCHEMA + ".task SET active = true WHERE task_type = 'DASHBOARD'");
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
    void firstFourthAndFifthSessionReportTheProgressAndTheFifthCreatesTheProfile() throws Exception {
        String code = register();

        Run first = session(code, code, "COLLECTION", false);
        assertProgress(first.finish, 1, false, false);
        assertEquals(0, first.finish.path("incompleteTests").size());
        // Son segmentin cevabı da aynı bilgiyi taşır; aradaki segmentlerde yok
        assertEquals(first.finish, first.lastComplete.path("profile"));
        assertTrue(first.middleComplete.path("profile").isNull());

        session(code, code, "COLLECTION", false);
        session(code, code, "COLLECTION", false);
        assertProgress(session(code, code, "COLLECTION", false).finish, 4, false, false);

        Run fifth = session(code, code, "COLLECTION", false);
        assertProgress(fifth.finish, 5, true, true);
        assertEquals(0, fifth.finish.path("incompleteTests").size());

        // Sonraki oturum: profil hazır ama bu oturumla oluşmadı
        assertProgress(session(code, code, "COLLECTION", false).finish, 5, true, false);
    }

    @Test
    void aSkippedStroopIsReportedAndDoesNotHoldBackTheProfile() throws Exception {
        String code = register();

        JsonNode first = session(code, code, "COLLECTION", true).finish;
        assertProgress(first, 1, false, false);
        assertEquals(1, first.path("incompleteTests").size());
        JsonNode stroop = first.path("incompleteTests").get(0);
        assertEquals("STROOP", stroop.path("test").asString());
        assertEquals(0, stroop.path("completedSessions").asInt());
        assertTrue(stroop.path("skippedThisSession").asBoolean());

        for (int i = 0; i < 3; i++) {
            session(code, code, "COLLECTION", false);
        }
        JsonNode fifth = session(code, code, "COLLECTION", false).finish;
        assertProgress(fifth, 5, true, true);
        JsonNode stillMissing = fifth.path("incompleteTests").get(0);
        assertEquals("STROOP", stillMissing.path("test").asString());
        assertEquals(4, stillMissing.path("completedSessions").asInt());
        assertFalse(stillMissing.path("skippedThisSession").asBoolean());
    }

    @Test
    void demoAndSomeoneElsesSessionsAreNotCountedAndGetNoAccountInformation() throws Exception {
        String owner = register();
        String other = register();
        assertProgress(session(owner, owner, "COLLECTION", false).finish, 1, false, false);

        // Hesap sahibinin demo oturumu: bilgi görünür, sayı artmaz
        Run demo = session(owner, owner, "DEMO", false);
        assertProgress(demo.finish, 1, false, false);
        assertEquals(demo.finish, demo.lastComplete.path("profile"));

        // Başkası sahibin hesabına giriyor: hesabın bilgisi dönmez, sayılmaz
        Run intruder = session(owner, other, "COLLECTION", false);
        assertTrue(intruder.finish.isNull());
        assertTrue(intruder.lastComplete.path("profile").isNull());
        assertTrue(session(owner, other, "DEMO", false).finish.isNull());

        // Diğer kişinin kendi hesabı yok; sahibin sayısı yalnızca kendi COLLECTION oturumuyla artar
        assertProgress(session(owner, owner, "COLLECTION", false).finish, 2, false, false);
    }

    @Test
    void theProgressHoldsOnlyCountsAndFlags() throws Exception {
        String code = register();
        JsonNode profile = session(code, code, "COLLECTION", true).finish;
        List<String> fields = new ArrayList<>();
        profile.propertyNames().forEach(fields::add);
        assertEquals(List.of("completedSessions", "requiredSessions", "profileReady", "completedNow",
                "incompleteTests"), fields);
        List<String> testFields = new ArrayList<>();
        profile.path("incompleteTests").get(0).propertyNames().forEach(testFields::add);
        assertEquals(List.of("test", "completedSessions", "skippedThisSession"), testFields);
    }

    private static void assertProgress(JsonNode profile, int completed, boolean ready, boolean completedNow) {
        assertEquals(completed, profile.path("completedSessions").asInt(), profile::toString);
        assertEquals(5, profile.path("requiredSessions").asInt());
        assertEquals(ready, profile.path("profileReady").asBoolean(), profile::toString);
        assertEquals(completedNow, profile.path("completedNow").asBoolean(), profile::toString);
    }

    // Tam bir oturum: giriş, testler, Bitir. finish: /finish cevabındaki profile (null olabilir)
    private record Run(JsonNode finish, JsonNode lastComplete, JsonNode middleComplete) {
    }

    private Run session(String account, String actor, String mode, boolean skipStroop) throws Exception {
        JsonNode login = read(postJson("/api/v1/auth/login", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true,"mode":"%s",
                 "skipStroop":%s}""".formatted(account, PASSWORD, actor, mode, skipStroop))
                .andExpect(status().isCreated()));
        String bank = login.path("bankSessionId").asString();
        JsonNode complete = read(complete(bank, login.path("loginSegment").path("sessionId").asString()));
        JsonNode middle = complete;
        for (JsonNode test : login.path("tests")) {
            middle = complete;
            JsonNode segment = read(postJson("/api/v1/bank-sessions/" + bank + "/segments",
                    "{\"segment\":\"" + test.asString() + "\"}").andExpect(status().isCreated()));
            complete = read(complete(bank, segment.path("sessionId").asString()));
        }
        assertTrue(complete.path("sessionCompleted").asBoolean());
        JsonNode finish = read(mockMvc.perform(post("/api/v1/bank-sessions/{b}/finish", bank)));
        assertEquals("COMPLETED", finish.path("status").asString());
        return new Run(finish.path("profile"), complete, middle);
    }

    private String register() throws Exception {
        String code = "P" + CODES.incrementAndGet() + "-X";
        postJson("/api/v1/auth/register", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true}"""
                .formatted(code, PASSWORD, code)).andExpect(status().isCreated());
        return code;
    }

    private ResultActions complete(String bank, String segment) throws Exception {
        return mockMvc.perform(post("/api/v1/bank-sessions/{b}/segments/{s}/complete", bank, segment))
                .andExpect(status().isOk());
    }

    private JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
