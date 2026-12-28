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

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Renk görme güçlüğü: girişte {@code skipStroop} seçilirse oturumda Stroop açılmaz, oturum Stroop'suz tamamlanır
 * ve seçim {@code bank_session.stroop_skipped}'te durur (admin'de görünür). Ayrıca V13 sonrası görev sürümleri
 * ve tuş olaylarındaki {@code key_code}.
 *
 * <p>Batarya DASHBOARD → STROOP: DASHBOARD'un extractor'ı olaysız da çalışır (BankApiIntegrationTest gibi
 * test yerine geçer). Ayrı {@value #SCHEMA} şemasında; sonunda silinir.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=${neuralid.test.jdbc-url}?currentSchema=" + StroopSkipIntegrationTest.SCHEMA,
        "spring.flyway.default-schema=" + StroopSkipIntegrationTest.SCHEMA,
        "spring.flyway.schemas=" + StroopSkipIntegrationTest.SCHEMA,
        "spring.flyway.clean-disabled=false",
        "neuralbank.admin.token=" + StroopSkipIntegrationTest.ADMIN_TOKEN,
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
class StroopSkipIntegrationTest {

    static final String SCHEMA = "stroop_skip_test";
    static final String ADMIN_TOKEN = "test-admin-token";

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
    void skippedStroopIsNeitherOfferedNorOpenedAndTheSessionCompletesWithoutIt() throws Exception {
        String code = register();
        JsonNode login = login(code, true);
        assertEquals("[\"DASHBOARD\"]", login.path("tests").toString());
        assertTrue(login.path("stroopSkipped").asBoolean());
        String bank = login.path("bankSessionId").asString();

        complete(bank, login.path("loginSegment").path("sessionId").asString())
                .andExpect(jsonPath("$.nextSegment").value("DASHBOARD"));
        String dashboard = startSegment(bank, "DASHBOARD").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        complete(bank, json.readTree(dashboard).path("sessionId").asString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextSegment").isEmpty())
                .andExpect(jsonPath("$.sessionCompleted").value(true));

        startSegment(bank, "STROOP").andExpect(status().is4xxClientError());
        mockMvc.perform(post("/api/v1/bank-sessions/{b}/finish", bank)).andExpect(status().isOk());

        assertEquals(Boolean.TRUE, jdbc.queryForObject(
                "SELECT stroop_skipped FROM bank_session WHERE bank_session_id = ?", Boolean.class, UUID.fromString(bank)));
        admin("/api/v1/admin/sessions/" + bank)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.stroopSkipped").value(true))
                .andExpect(jsonPath("$.session.status").value("COMPLETED"))
                .andExpect(jsonPath("$.segments.length()").value(2));
    }

    @Test
    void withoutTheChoiceStroopFollowsAndIsRequired() throws Exception {
        String code = register();
        JsonNode login = login(code, false);
        assertEquals("[\"DASHBOARD\",\"STROOP\"]", login.path("tests").toString());
        assertFalse(login.path("stroopSkipped").asBoolean());
        String bank = login.path("bankSessionId").asString();

        complete(bank, login.path("loginSegment").path("sessionId").asString());
        String dashboard = json.readTree(startSegment(bank, "DASHBOARD").andReturn().getResponse().getContentAsString())
                .path("sessionId").asString();
        complete(bank, dashboard)
                .andExpect(jsonPath("$.nextSegment").value("STROOP"))
                .andExpect(jsonPath("$.sessionCompleted").value(false));
        mockMvc.perform(post("/api/v1/bank-sessions/{b}/finish", bank)).andExpect(status().isConflict());

        // Stroop'un V13'teki sürümü (24 deneme) açılır
        JsonNode stroop = json.readTree(startSegment(bank, "STROOP").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        assertEquals("aaaaaaaa-0000-0000-0000-000000000014", jdbc.queryForObject(
                "SELECT task_id::text FROM task_session WHERE session_id = ?", String.class,
                UUID.fromString(stroop.path("sessionId").asString())));
        complete(bank, stroop.path("sessionId").asString()).andExpect(jsonPath("$.sessionCompleted").value(true));
        admin("/api/v1/admin/sessions/" + bank).andExpect(jsonPath("$.session.stroopSkipped").value(false));
    }

    // Stroop alıştırması yalnızca ilk seferde zorunlu: ikinci oturumda segment cevabı seenBefore=true der.
    // Yarıda bırakılan Stroop sayılmaz; başka bir kişinin oturumu bu kişiyi etkilemez.
    @Test
    void seenBeforeIsTrueOnlyAfterTheActorFinishedTheTestOnce() throws Exception {
        String code = register();
        assertFalse(stroopSegment(code, false).path("seenBefore").asBoolean());   // ilk: açılıp yarıda kaldı
        JsonNode first = stroopSegment(code, true);                               // yarıda kalan sayılmadı
        assertFalse(first.path("seenBefore").asBoolean());
        assertTrue(stroopSegment(code, false).path("seenBefore").asBoolean());    // bir kez bitirdikten sonra
        assertFalse(stroopSegment(register(), false).path("seenBefore").asBoolean());
    }

    // Oturum açar, LOGIN ve DASHBOARD'u geçer, Stroop'u açar; finish ise Stroop'u da bitirir
    private JsonNode stroopSegment(String code, boolean finish) throws Exception {
        JsonNode login = login(code, false);
        assertFalse(login.path("loginSegment").path("seenBefore").isMissingNode());
        String bank = login.path("bankSessionId").asString();
        complete(bank, login.path("loginSegment").path("sessionId").asString());
        String dashboard = json.readTree(startSegment(bank, "DASHBOARD").andReturn().getResponse().getContentAsString())
                .path("sessionId").asString();
        complete(bank, dashboard);
        JsonNode stroop = json.readTree(startSegment(bank, "STROOP").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        if (finish) {
            complete(bank, stroop.path("sessionId").asString()).andExpect(jsonPath("$.sessionCompleted").value(true));
        } else {
            mockMvc.perform(post("/api/v1/bank-sessions/{b}/end", bank));
        }
        return stroop;
    }

    // V13: kısalan testlerin eski satırları pasif, yenileri aktif; çizgi takibi değişmedi
    @Test
    void shortenedTestsHaveNewTaskRows() {
        List<String> active = jdbc.queryForList(
                "SELECT task_id::text FROM task WHERE active AND (language IS NULL OR language = 'TR') AND task_type IN "
                        + "('DIGIT_CODE','MOUSE_TARGET','MOUSE_SLIDER','MOUSE_TRACE','STROOP') ORDER BY task_id",
                String.class);
        assertEquals(List.of("aaaaaaaa-0000-0000-0000-000000000008", "aaaaaaaa-0000-0000-0000-000000000011",
                "aaaaaaaa-0000-0000-0000-000000000012", "aaaaaaaa-0000-0000-0000-000000000013",
                "aaaaaaaa-0000-0000-0000-000000000014"), active);
    }

    // Tuş olaylarındaki KeyboardEvent.code (isteğe bağlı alan) olduğu gibi saklanır
    @Test
    void keyCodeIsStoredWithTheEvent() throws Exception {
        String code = register();
        JsonNode login = login(code, false);
        String segment = login.path("loginSegment").path("sessionId").asString();
        postJson("/api/v1/logs/sync", """
                {"sessionID":"%s","events":[
                {"eventType":"KEYSTROKE","timestamp":1000,"value":"7","sequenceNo":0,"code":"Numpad7"},
                {"eventType":"KEYSTROKE","timestamp":1100,"value":"LETTER","sequenceNo":1}]}""".formatted(segment))
                .andExpect(status().isAccepted());
        List<String> codes = jdbc.queryForList(
                "SELECT key_code FROM interaction_event WHERE session_id = ? ORDER BY sequence_no", String.class,
                UUID.fromString(segment));
        assertEquals("Numpad7", codes.get(0));
        assertEquals(null, codes.get(1));
    }

    private String register() throws Exception {
        String code = "K" + CODES.incrementAndGet() + "-X";
        postJson("/api/v1/auth/register", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true}"""
                .formatted(code, PASSWORD, code)).andExpect(status().isCreated());
        return code;
    }

    private JsonNode login(String code, boolean skipStroop) throws Exception {
        String body = postJson("/api/v1/auth/login", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true,"mode":"COLLECTION",
                 "skipStroop":%s}""".formatted(code, PASSWORD, code, skipStroop))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private ResultActions startSegment(String bank, String segment) throws Exception {
        return postJson("/api/v1/bank-sessions/" + bank + "/segments", "{\"segment\":\"" + segment + "\"}");
    }

    private ResultActions complete(String bank, String segment) throws Exception {
        return mockMvc.perform(post("/api/v1/bank-sessions/{b}/segments/{s}/complete", bank, segment));
    }

    private ResultActions admin(String path) throws Exception {
        return mockMvc.perform(get(path).header("X-Admin-Token", ADMIN_TOKEN));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
