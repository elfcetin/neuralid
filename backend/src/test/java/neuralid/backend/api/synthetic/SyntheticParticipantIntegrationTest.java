package neuralid.backend.api.synthetic;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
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
 * Sentetik katılımcılar: kayıtta synthetic=true yalnızca geçerli X-Admin-Token ile; gerçek ve sentetik
 * katılımcı aynı oturumda karışamaz; admin listesi sentetik oturumları işaretler ve süzer. Ayrı şema.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/${DB_NAME}?currentSchema=" + SyntheticParticipantIntegrationTest.SCHEMA,
        "spring.flyway.default-schema=" + SyntheticParticipantIntegrationTest.SCHEMA,
        "spring.flyway.schemas=" + SyntheticParticipantIntegrationTest.SCHEMA,
        "spring.flyway.clean-disabled=false",
        "neuralbank.admin.token=" + SyntheticParticipantIntegrationTest.TOKEN
})
@AutoConfigureMockMvc
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SyntheticParticipantIntegrationTest {

    static final String SCHEMA = "synthetic_participant_test";
    static final String TOKEN = "test-admin-token";

    private static final String PASSWORD = "synth3tic-pass";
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
    void syntheticRegistrationRequiresAdminToken() throws Exception {
        String code = nextCode("SYN");
        register(code, true, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SYNTHETIC_FORBIDDEN"));
        register(code, true, "wrong-token").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SYNTHETIC_FORBIDDEN"));
        // Reddedilen istek hiçbir satır yazmaz
        assertEquals(0, count("SELECT count(*) FROM participant WHERE participant_id = ?", participantId(code)));

        register(code, true, TOKEN).andExpect(status().isCreated());
        assertTrue(synthetic(code));
    }

    @Test
    void normalRegistrationIsUnchanged() throws Exception {
        // Alan yok, false ya da token'sız: her biri gerçek katılımcı
        String plain = nextCode("P");
        postJson("/api/v1/auth/register", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true}"""
                .formatted(plain, PASSWORD, plain)).andExpect(status().isCreated());
        assertFalse(synthetic(plain));

        String explicitFalse = nextCode("P");
        register(explicitFalse, false, null).andExpect(status().isCreated());
        assertFalse(synthetic(explicitFalse));

        // Token gönderen ama sentetik istemeyen kayıt da gerçek kalır
        String withToken = nextCode("P");
        register(withToken, false, TOKEN).andExpect(status().isCreated());
        assertFalse(synthetic(withToken));
    }

    @Test
    void realAndSyntheticNeverMix() throws Exception {
        String real = nextCode("P");
        register(real, false, null).andExpect(status().isCreated());
        String synth = nextCode("SYN");
        register(synth, true, TOKEN).andExpect(status().isCreated());
        String synth2 = nextCode("SYN");
        register(synth2, true, TOKEN).andExpect(status().isCreated());
        int sessionsBefore = count("SELECT count(*) FROM bank_session");

        // Sentetik kişi gerçek hesaba, gerçek kişi sentetik hesaba giremez
        login(real, synth).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SYNTHETIC_MISMATCH"));
        login(synth, real).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SYNTHETIC_MISMATCH"));
        // Hiç kaydı olmayan yeni kod gerçek sayılır: sentetik hesaba giremez, satırı da oluşmaz
        String stranger = nextCode("X");
        login(synth, stranger).andExpect(status().isConflict());
        assertEquals(0, count("SELECT count(*) FROM participant WHERE participant_id = ?", participantId(stranger)));
        assertEquals(sessionsBefore, count("SELECT count(*) FROM bank_session"));

        // Aynı türden kişiler: sentetik saldırgan sentetik hesaba, gerçek kişi gerçek hesaba
        login(synth, synth2).andExpect(status().isCreated());
        login(real, real).andExpect(status().isCreated());
        login(real, nextCode("X")).andExpect(status().isCreated());

        // Gerçek katılımcı satırı varken aynı kodla sentetik kayıt (gerçek bir saldırganın kodu) reddedilir
        String attacker = nextCode("X");
        login(real, attacker).andExpect(status().isCreated());
        register(attacker, true, TOKEN).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNTHETIC_MISMATCH"));
        assertFalse(synthetic(attacker));
        assertEquals(0, count("SELECT count(*) FROM bank_account WHERE participant_id = ?", participantId(attacker)));
    }

    @Test
    void adminListMarksAndFiltersSyntheticSessions() throws Exception {
        String real = nextCode("P");
        register(real, false, null).andExpect(status().isCreated());
        String synth = nextCode("SYN");
        register(synth, true, TOKEN).andExpect(status().isCreated());
        String realSession = sessionId(login(real, real));
        String synthSession = sessionId(login(synth, synth));

        assertEquals(List.of(realSession, synthSession), sessions(null, realSession, synthSession));
        assertEquals(List.of(realSession), sessions("REAL", realSession, synthSession));
        assertEquals(List.of(synthSession), sessions("SYNTHETIC", realSession, synthSession));

        JsonNode detail = json.readTree(mockMvc.perform(admin(get("/api/v1/admin/sessions/{id}", synthSession)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertTrue(detail.path("session").path("synthetic").asBoolean(), detail.toString());

        mockMvc.perform(admin(get("/api/v1/admin/sessions").param("source", "MIXED"))).andExpect(status().isBadRequest());
    }

    // --- yardımcılar ---

    // Listedeki (en yeni önce) bu testin oturumları, açılış sırasıyla. Her satırda synthetic doğru;
    // source verilmişse listedeki her satır o türden.
    private List<String> sessions(String source, String realSession, String synthSession) throws Exception {
        MockHttpServletRequestBuilder request = admin(get("/api/v1/admin/sessions").param("limit", "200"));
        if (source != null) {
            request.param("source", source);
        }
        JsonNode page = json.readTree(mockMvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertTrue(page.path("items").size() > 0, page.toString());
        List<String> found = new ArrayList<>();
        for (JsonNode row : page.path("items")) {
            String id = row.path("bankSessionId").asString();
            if (id.equals(realSession) || id.equals(synthSession)) {
                assertEquals(id.equals(synthSession), row.path("synthetic").asBoolean(), row.toString());
                found.addFirst(id);
            }
            if (source != null) {
                assertEquals("SYNTHETIC".equals(source), row.path("synthetic").asBoolean(), row.toString());
            }
        }
        return found;
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return request.header("X-Admin-Token", TOKEN);
    }

    private String sessionId(ResultActions login) throws Exception {
        return json.readTree(login.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
                .path("bankSessionId").asString();
    }

    private static String nextCode(String prefix) {
        return prefix + "-" + CODES.incrementAndGet();
    }

    private ResultActions register(String code, boolean synthetic, String token) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true,"synthetic":%s}"""
                        .formatted(code, PASSWORD, code, synthetic));
        if (token != null) {
            request.header("X-Admin-Token", token);
        }
        return mockMvc.perform(request);
    }

    private ResultActions login(String account, String actor) throws Exception {
        return postJson("/api/v1/auth/login", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true,"mode":"COLLECTION"}"""
                .formatted(account, PASSWORD, actor));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private boolean synthetic(String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT synthetic FROM participant WHERE participant_id = ?", Boolean.class, participantId(code)));
    }

    private UUID participantId(String code) {
        return neuralid.backend.service.bank.ParticipantIds.of(code);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }
}
