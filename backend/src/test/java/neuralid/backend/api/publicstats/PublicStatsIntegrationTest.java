package neuralid.backend.api.publicstats;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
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
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /public/stats: yalnızca toplu sayılar; kimlik ve tek kişiye ait veri yok; 5 kişiden az grup gizli.
 * Testler sırayla veri ekler (boş → 4 kişi → 6 gerçek + 2 saldırgan → sentetik işaret). Ayrı şema.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/${DB_NAME}?currentSchema=" + PublicStatsIntegrationTest.SCHEMA,
        "spring.flyway.default-schema=" + PublicStatsIntegrationTest.SCHEMA,
        "spring.flyway.schemas=" + PublicStatsIntegrationTest.SCHEMA,
        "spring.flyway.clean-disabled=false"
})
@AutoConfigureMockMvc
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PublicStatsIntegrationTest {

    static final String SCHEMA = "public_stats_test";

    private static final String PASSWORD = "demo-şifre-1";
    private static final AtomicInteger CODES = new AtomicInteger();

    // Cevapta bulunabilecek alanların tamamı: kimlik taşıyan alan eklenirse test kırılır
    private static final Set<String> ALLOWED_FIELDS = Set.of(
            "dataSource", "generatedAt", "minGroupSize", "enoughData", "totals", "participants", "sessions",
            "assessedSessions", "thresholds", "stepUpAt", "blockAt", "verificationThreshold", "riskHistogram",
            "binWidth", "binCount", "max", "groups", "group", "suppressed", "people", "decisions", "allow",
            "stepUp", "block", "segments", "segment", "assessments", "meanBehaviorScore", "meanSegmentRisk");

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
    private final List<String> codes = new ArrayList<>();

    @AfterAll
    void dropSchema() {
        jdbc.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
    }

    @Test
    @Order(1)
    void emptyDatabaseReturnsNoNumbers() throws Exception {
        JsonNode stats = stats();
        assertEquals("real", stats.path("dataSource").asString());
        assertEquals(5, stats.path("minGroupSize").asInt());
        assertFalse(stats.path("enoughData").asBoolean());
        assertTrue(stats.path("totals").isNull());
        assertEquals(500, stats.path("thresholds").path("stepUpAt").asInt());
        assertEquals(10, stats.path("riskHistogram").path("binCount").asInt());
        assertAllGroupsSuppressed(stats);
        assertEquals(0, stats.path("segments").size());
    }

    @Test
    @Order(2)
    void fewerThanFivePeopleRevealNothing() throws Exception {
        for (int i = 0; i < 4; i++) {
            visit(register(), null);
        }
        assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM risk_assessment", Integer.class));

        JsonNode stats = stats();
        assertFalse(stats.path("enoughData").asBoolean());
        assertTrue(stats.path("totals").isNull());
        assertAllGroupsSuppressed(stats);
        assertNoPersonalData(stats);
    }

    @Test
    @Order(3)
    void groupsBelowFivePeopleAreHidden() throws Exception {
        visit(register(), null);
        visit(register(), null);
        // İki saldırgan: başkasının hesabına kendi kodlarıyla giriş (saldırgan grubu 2 kişi)
        visit(codes.get(0), "ATK-1");
        visit(codes.get(1), "ATK-2");
        // Profil varmış gibi: skorlanmış segmentler (segment istatistikleri için)
        jdbc.update("UPDATE risk_assessment SET profile_status = 'SCORED', behavior_score = 2.0, segment_risk = 333");

        JsonNode stats = stats();
        assertTrue(stats.path("enoughData").asBoolean());
        assertEquals(8, stats.path("totals").path("participants").asInt());
        assertEquals(8, stats.path("totals").path("sessions").asInt());
        assertEquals(8, stats.path("totals").path("assessedSessions").asInt());

        JsonNode genuine = group(stats.path("groups"), "GENUINE");
        assertFalse(genuine.path("suppressed").asBoolean());
        assertEquals(6, genuine.path("people").asInt());
        assertEquals(6, genuine.path("sessions").asInt());
        JsonNode decisions = genuine.path("decisions");
        assertEquals(6, decisions.path("allow").asInt() + decisions.path("stepUp").asInt() + decisions.path("block").asInt());
        int binned = 0;
        for (JsonNode bin : genuine.path("riskHistogram")) {
            binned += bin.asInt();
        }
        assertEquals(10, genuine.path("riskHistogram").size());
        assertEquals(6, binned);

        // Saldırgan grubu 2 kişi: sayısız döner
        assertSuppressed(group(stats.path("groups"), "ATTACKER"));

        assertEquals(1, stats.path("segments").size());
        JsonNode login = stats.path("segments").get(0);
        assertEquals("LOGIN", login.path("segment").asString());
        JsonNode loginGenuine = group(login.path("groups"), "GENUINE");
        assertEquals(6, loginGenuine.path("people").asInt());
        assertEquals(2.0, loginGenuine.path("meanBehaviorScore").asDouble());
        assertEquals(333.0, loginGenuine.path("meanSegmentRisk").asDouble());
        JsonNode loginAttacker = group(login.path("groups"), "ATTACKER");
        assertTrue(loginAttacker.path("suppressed").asBoolean());
        assertTrue(loginAttacker.path("meanBehaviorScore").isNull());

        assertNoPersonalData(stats);
    }

    @Test
    @Order(4)
    void dataSourceFollowsTheSyntheticFlag() throws Exception {
        assertEquals("real", stats().path("dataSource").asString());

        jdbc.update("UPDATE participant SET synthetic = true WHERE participant_id IN (SELECT actor_id FROM bank_session LIMIT 1)");
        assertEquals("mixed", stats().path("dataSource").asString());

        jdbc.update("UPDATE participant SET synthetic = true");
        assertEquals("synthetic", stats().path("dataSource").asString());

        jdbc.update("UPDATE participant SET synthetic = false");
        assertEquals("real", stats().path("dataSource").asString());
    }

    @Test
    @Order(5)
    void endpointIsPublicAndCacheable() throws Exception {
        mockMvc.perform(get("/api/v1/public/stats"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=60, public"));
    }

    // DEMO oturumları (sunum, kendi kendini deneme) çalışma verisi değil: hiçbir sayıya girmez.
    // 5'er yeni gerçek kullanıcı ve saldırgan: sayılsalardı saldırgan grubu görünür hale gelirdi.
    @Test
    @Order(6)
    void demoSessionsAreNotCounted() throws Exception {
        JsonNode before = withoutTimestamp(stats());
        List<String> existing = List.copyOf(codes);
        for (int i = 0; i < 5; i++) {
            visit(register(), null, "DEMO");
            visit(existing.get(i), "ATK-D" + i, "DEMO");
        }
        visit(existing.get(0), null, "DEMO");
        jdbc.update("UPDATE risk_assessment SET profile_status = 'SCORED', behavior_score = 9.0, segment_risk = 999"
                + " WHERE bank_session_id IN (SELECT bank_session_id FROM bank_session WHERE mode = 'DEMO')");
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM bank_session WHERE mode = 'DEMO'", Integer.class) >= 11);

        JsonNode after = stats();
        assertEquals(before, withoutTimestamp(after));
        assertEquals(8, after.path("totals").path("participants").asInt());
        assertSuppressed(group(after.path("groups"), "ATTACKER"));

        // Yalnızca DEMO oturumu yapanların sentetik olması veri kaynağını değiştirmez
        jdbc.update("UPDATE participant SET synthetic = true WHERE participant_id IN"
                + " (SELECT actor_id FROM bank_session WHERE mode = 'DEMO')"
                + " AND participant_id NOT IN (SELECT actor_id FROM bank_session WHERE mode = 'COLLECTION')"
                + " AND participant_id NOT IN (SELECT account_id FROM bank_session WHERE mode = 'COLLECTION')");
        assertEquals("real", stats().path("dataSource").asString());
        assertNoPersonalData(after);
    }

    // --- yardımcılar ---

    private static JsonNode withoutTimestamp(JsonNode stats) {
        ((tools.jackson.databind.node.ObjectNode) stats).remove("generatedAt");
        return stats;
    }

    private JsonNode stats() throws Exception {
        String body = mockMvc.perform(get("/api/v1/public/stats"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private static JsonNode group(JsonNode groups, String kind) {
        for (JsonNode g : groups) {
            if (kind.equals(g.path("group").asString())) {
                return g;
            }
        }
        throw new AssertionError("no group " + kind + " in " + groups);
    }

    private static void assertAllGroupsSuppressed(JsonNode stats) {
        assertEquals(2, stats.path("groups").size());
        assertSuppressed(group(stats.path("groups"), "GENUINE"));
        assertSuppressed(group(stats.path("groups"), "ATTACKER"));
    }

    private static void assertSuppressed(JsonNode group) {
        assertTrue(group.path("suppressed").asBoolean());
        for (String field : List.of("people", "sessions", "decisions", "riskHistogram")) {
            assertTrue(group.path(field).isNull(), field + " must be null in " + group);
        }
    }

    // Hiçbir kimlik, katılımcı kodu ya da izin verilmeyen alan yok
    private void assertNoPersonalData(JsonNode stats) {
        String body = stats.toString();
        List<String> identifiers = new ArrayList<>();
        identifiers.addAll(jdbc.queryForList("SELECT participant_id::text FROM participant", String.class));
        identifiers.addAll(jdbc.queryForList("SELECT bank_session_id::text FROM bank_session", String.class));
        identifiers.addAll(jdbc.queryForList("SELECT session_id::text FROM task_session", String.class));
        identifiers.addAll(codes);
        identifiers.addAll(List.of("ATK-1", "ATK-2"));
        assertFalse(identifiers.isEmpty());
        for (String id : identifiers) {
            assertFalse(body.contains(id), "response leaks " + id);
        }
        Set<String> fields = new TreeSet<>();
        collectFields(stats, fields);
        assertTrue(ALLOWED_FIELDS.containsAll(fields), "unexpected fields: " + fields);
    }

    private static void collectFields(JsonNode node, Set<String> into) {
        if (node.isObject()) {
            for (var entry : node.properties()) {
                into.add(entry.getKey());
                collectFields(entry.getValue(), into);
            }
        } else if (node.isArray()) {
            node.forEach(child -> collectFields(child, into));
        }
    }

    private String register() throws Exception {
        String code = "S" + CODES.incrementAndGet() + "-X";
        postJson("/api/v1/auth/register", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true}"""
                .formatted(code, PASSWORD, code)).andExpect(status().isCreated());
        codes.add(code);
        return code;
    }

    // Giriş ve LOGIN segmentinin kapanışı (boş batarya: oturum tamamlanır). actor null ise hesap sahibi.
    private void visit(String account, String actor) throws Exception {
        visit(account, actor, "COLLECTION");
    }

    private void visit(String account, String actor, String mode) throws Exception {
        String login = postJson("/api/v1/auth/login", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true,"mode":"%s"}"""
                .formatted(account, PASSWORD, actor == null ? account : actor, mode))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        JsonNode body = json.readTree(login);
        mockMvc.perform(post("/api/v1/bank-sessions/{b}/segments/{s}/complete",
                        body.path("bankSessionId").asString(), body.path("loginSegment").path("sessionId").asString()))
                .andExpect(status().isOk());
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
