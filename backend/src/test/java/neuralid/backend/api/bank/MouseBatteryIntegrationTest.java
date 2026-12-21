package neuralid.backend.api.bank;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.testsupport.MouseSim;
import neuralid.backend.testsupport.MouseSim.Style;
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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Batarya (V12'den önceki varsayılan, burada sabit): LOGIN → PARAGRAPH → MOUSE_TARGET → MOUSE_SLIDER → MOUSE_TRACE,
 * ağırlıklar 0,25 / 0,30 / 0,15 / 0,15 / 0,15. Tam akış: giriş, paragraf, üç fare testi (olaylar istemcinin
 * gönderdiği biçimde /logs/sync ile), Bitir. Fare özellikleri, cihaz bilgisi (oturumda), admin özeti ve
 * BOT_MOUSE kuralı. Ayrı {@value #SCHEMA} şemasında, yerel test veritabanında.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=${neuralid.test.jdbc-url}?currentSchema=" + MouseBatteryIntegrationTest.SCHEMA,
        "spring.flyway.default-schema=" + MouseBatteryIntegrationTest.SCHEMA,
        "spring.flyway.schemas=" + MouseBatteryIntegrationTest.SCHEMA,
        "spring.flyway.clean-disabled=false",
        // Bu test paragraf + üç fare testi bataryası için yazıldı (V12'den önceki varsayılan) ve onu sabitler;
        // kod girişi ile Stroop kendi birim testlerinde sınanır.
        "neuralbank.battery.tests=PARAGRAPH,MOUSE_TARGET,MOUSE_SLIDER,MOUSE_TRACE",
        "neuralbank.risk.weights.LOGIN=0.25",
        "neuralbank.risk.weights.PARAGRAPH=0.30",
        "neuralbank.risk.weights.MOUSE_TARGET=0.15",
        "neuralbank.risk.weights.MOUSE_SLIDER=0.15",
        "neuralbank.risk.weights.MOUSE_TRACE=0.15",
        "neuralbank.risk.weights.DIGIT_CODE=0",
        "neuralbank.risk.weights.STROOP=0"
})
@AutoConfigureMockMvc
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MouseBatteryIntegrationTest {

    static final String SCHEMA = "mouse_battery_test";

    private static final String PASSWORD = "demo-şifre-1";
    private static final String ADMIN = "neuralbank-demo-admin";
    private static final List<String> TESTS = List.of("PARAGRAPH", "MOUSE_TARGET", "MOUSE_SLIDER", "MOUSE_TRACE");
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
    void migrationAddsTheMouseTasksAndDeviceColumns() {
        assertEquals(List.of("MOUSE_SLIDER", "MOUSE_TARGET", "MOUSE_TRACE"), jdbc.queryForList(
                "SELECT task_type FROM task WHERE active AND task_type LIKE 'MOUSE\\_%' ORDER BY task_type", String.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version = '11' AND success", Integer.class));
        assertEquals(4, jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns WHERE table_schema = ? AND table_name = 'bank_session'
                AND column_name IN ('input_device', 'screen_width', 'screen_height', 'device_pixel_ratio')""",
                Integer.class, SCHEMA));
    }

    // Tam akış (COLLECTION): her segment sırayla açılır ve kapanır; son segmentten sonra Bitir
    @Test
    void fullBatteryRecordsMouseFeaturesDeviceAndAdminSummary() throws Exception {
        JsonNode login = login(register(), "COLLECTION");
        assertEquals(TESTS.toString().replace(" ", ""), login.path("tests").toString().replace("\"", ""));
        String bank = login.path("bankSessionId").asString();
        complete(bank, login.path("loginSegment").path("sessionId").asString())
                .andExpect(status().isOk()).andExpect(jsonPath("$.nextSegment").value("PARAGRAPH"));
        complete(bank, open(bank, "PARAGRAPH")).andExpect(status().isOk())
                .andExpect(jsonPath("$.nextSegment").value("MOUSE_TARGET"));

        // Sıra atlanamaz
        postJson("/api/v1/bank-sessions/" + bank + "/segments", "{\"segment\":\"MOUSE_TRACE\"}")
                .andExpect(jsonPath("$.code").value("SEGMENT_OUT_OF_ORDER"));

        String target = open(bank, "MOUSE_TARGET");
        sync(target, MouseSim.target(Style.HUMAN, "trackpad", 11).events());
        complete(bank, target).andExpect(status().isOk())
                .andExpect(jsonPath("$.nextSegment").value("MOUSE_SLIDER"))
                .andExpect(jsonPath("$.sessionCompleted").value(false));

        String slider = open(bank, "MOUSE_SLIDER");
        sync(slider, MouseSim.slider(Style.HUMAN, "trackpad", 12).events());
        complete(bank, slider).andExpect(status().isOk()).andExpect(jsonPath("$.nextSegment").value("MOUSE_TRACE"));

        String trace = open(bank, "MOUSE_TRACE");
        sync(trace, MouseSim.trace(Style.HUMAN, "trackpad", 3, 13).events());
        complete(bank, trace).andExpect(status().isOk())
                .andExpect(jsonPath("$.nextSegment").isEmpty())
                .andExpect(jsonPath("$.sessionCompleted").value(true));
        finish(bank).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));

        // Özellikler ham olaylardan; her fare segmentinde yalnızca kendi önekli özellikleri
        assertEquals(150, feature(target, "tgt_fittsSlopeMs"), 5);
        assertEquals(1.0, feature(slider, "sld_postReleaseCorrectionCount"));
        assertEquals(1.0, feature(trace, "trc_correctionCount"));
        assertEquals(List.of(), jdbc.queryForList("""
                SELECT n FROM behavior_vector, unnest(feature_names) n
                WHERE session_id IN (?, ?, ?) AND n NOT LIKE 'tgt\\_%' AND n NOT LIKE 'sld\\_%' AND n NOT LIKE 'trc\\_%'""",
                String.class, UUID.fromString(target), UUID.fromString(slider), UUID.fromString(trace)));
        // İnsan benzeri hareket: kural yok
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM risk_assessment WHERE bank_session_id = ? AND cardinality(rules_fired) > 0",
                Integer.class, UUID.fromString(bank)));

        // Cihaz bilgisi oturumda
        Map<String, Object> device = jdbc.queryForMap("""
                SELECT input_device, screen_width, screen_height, device_pixel_ratio FROM bank_session
                WHERE bank_session_id = ?""", UUID.fromString(bank));
        assertEquals(Map.of("input_device", "trackpad", "screen_width", 1440, "screen_height", 900,
                "device_pixel_ratio", 2.0), device);

        mockMvc.perform(get("/api/v1/admin/sessions/{b}", bank).header("X-Admin-Token", ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.status").value("COMPLETED"))
                .andExpect(jsonPath("$.session.inputDevice").value("trackpad"))
                .andExpect(jsonPath("$.session.screenWidth").value(1440))
                .andExpect(jsonPath("$.session.screenHeight").value(900))
                .andExpect(jsonPath("$.session.devicePixelRatio").value(2.0))
                .andExpect(jsonPath("$.segments.length()").value(5))
                .andExpect(jsonPath("$.segments[2].segment").value("MOUSE_TARGET"))
                .andExpect(jsonPath("$.segments[2].status").value("PROCESSED"))
                .andExpect(jsonPath("$.segments[3].segment").value("MOUSE_SLIDER"))
                .andExpect(jsonPath("$.segments[4].segment").value("MOUSE_TRACE"))
                // Fare özetleri
                .andExpect(jsonPath("$.segments[2].summary.length()").value(6))
                .andExpect(jsonPath("$.segments[2].summary[1].label").value("Fitts eğimi"))
                .andExpect(jsonPath("$.segments[2].summary[1].unit").value("ms/bit"))
                .andExpect(jsonPath("$.segments[2].summary[3].unit").value("px/sn"))
                .andExpect(jsonPath("$.segments[3].summary.length()").value(5))
                .andExpect(jsonPath("$.segments[3].summary[3].label").value("Bırakma sonrası düzeltme"))
                .andExpect(jsonPath("$.segments[3].summary[3].value").value(1.0))
                .andExpect(jsonPath("$.segments[4].summary.length()").value(5))
                .andExpect(jsonPath("$.segments[4].summary[0].label").value("Yoldan sapma (RMS)"))
                .andExpect(jsonPath("$.segments[4].summary[0].unit").value("px"));
        // Listede de görünür
        mockMvc.perform(get("/api/v1/admin/sessions").header("X-Admin-Token", ADMIN))
                .andExpect(jsonPath("$.items[?(@.bankSessionId == '" + bank + "')].inputDevice").value("trackpad"));
    }

    // Sabit hızlı, dümdüz hareket (DEMO): BOT_MOUSE, nedenlerde ve kararda; ağırlıklar kararın config'inde
    @Test
    void botLikeTargetMovementFiresBotMouse() throws Exception {
        JsonNode login = login(register(), "DEMO");
        String bank = login.path("bankSessionId").asString();
        complete(bank, login.path("loginSegment").path("sessionId").asString()).andExpect(status().isOk());
        complete(bank, open(bank, "PARAGRAPH")).andExpect(status().isOk());

        String target = open(bank, "MOUSE_TARGET");
        sync(target, MouseSim.target(Style.BOT, "mouse", 5).events());
        complete(bank, target).andExpect(status().isOk())
                .andExpect(jsonPath("$.risk.reasons[?(@.rule == 'BOT_MOUSE')].points").value(400))
                .andExpect(jsonPath("$.risk.reasons[?(@.rule == 'BOT_MOUSE')].segments[0]").value("MOUSE_TARGET"));
        assertEquals("{BOT_MOUSE}", jdbc.queryForObject(
                "SELECT rules_fired::text FROM risk_assessment WHERE session_id = ?", String.class, UUID.fromString(target)));
        assertEquals("mouse", jdbc.queryForObject("SELECT input_device FROM bank_session WHERE bank_session_id = ?",
                String.class, UUID.fromString(bank)));

        Map<String, Object> weights = jdbc.queryForMap("""
                SELECT (config->'risk'->'weights'->>'LOGIN')::float8 AS login,
                       (config->'risk'->'weights'->>'PARAGRAPH')::float8 AS paragraph,
                       (config->'risk'->'weights'->>'MOUSE_TARGET')::float8 AS target,
                       (config->'risk'->'weights'->>'MOUSE_SLIDER')::float8 AS slider,
                       (config->'risk'->'weights'->>'MOUSE_TRACE')::float8 AS trace
                FROM risk_assessment WHERE session_id = ?""", UUID.fromString(target));
        assertEquals(Map.of("login", 0.25, "paragraph", 0.30, "target", 0.15, "slider", 0.15, "trace", 0.15), weights);
        assertTrue(jdbc.queryForObject("SELECT (config->'risk'->'rules'->'botMouse'->>'maxSpeedCv')::float8"
                + " FROM risk_assessment WHERE session_id = ?", Double.class, UUID.fromString(target)) > 0);
    }

    // Fare testinde klavye olayı (ör. yanlışlıkla basılan tuş) özellik üretmez, akış bozulmaz
    @Test
    void keyboardEventsInAMouseSegmentAreIgnored() throws Exception {
        JsonNode login = login(register(), "COLLECTION");
        String bank = login.path("bankSessionId").asString();
        complete(bank, login.path("loginSegment").path("sessionId").asString()).andExpect(status().isOk());
        complete(bank, open(bank, "PARAGRAPH")).andExpect(status().isOk());
        String target = open(bank, "MOUSE_TARGET");
        postJson("/api/v1/logs/sync", """
                {"sessionID":"%s","events":[
                {"eventType":"KEYSTROKE","timestamp":1000,"value":"a","sequenceNo":0},
                {"eventType":"KEY_UP","timestamp":1090,"value":"a","sequenceNo":1}]}""".formatted(target))
                .andExpect(status().isAccepted());
        complete(bank, target).andExpect(status().isOk());
        assertEquals(List.of(), jdbc.queryForList("""
                SELECT n FROM behavior_vector, unnest(feature_names) n WHERE session_id = ? AND n NOT LIKE 'tgt\\_%'""",
                String.class, UUID.fromString(target)));
        // Fare testi yapılmış ama MOUSE_DEVICE yok: cihaz bilinmiyor
        assertEquals(null, jdbc.queryForObject("SELECT input_device FROM bank_session WHERE bank_session_id = ?",
                String.class, UUID.fromString(bank)));
    }

    private String register() throws Exception {
        String code = "M" + CODES.incrementAndGet() + "-X";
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

    private String open(String bank, String segment) throws Exception {
        return json.readTree(postJson("/api/v1/bank-sessions/" + bank + "/segments", "{\"segment\":\"" + segment + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
                .path("sessionId").asString();
    }

    // İstemci gibi 500'lük parçalarla
    private void sync(String segment, List<NewInteractionEvent> events) throws Exception {
        for (int i = 0; i < events.size(); i += 500) {
            postJson("/api/v1/logs/sync", "{\"sessionID\":\"" + segment + "\",\"events\":"
                    + MouseSim.json(events.subList(i, Math.min(events.size(), i + 500))) + "}")
                    .andExpect(status().isAccepted());
        }
    }

    private double feature(String session, String name) {
        return jdbc.queryForObject("""
                SELECT features[array_position(feature_names, ?)] FROM behavior_vector WHERE session_id = ?""",
                Double.class, name, UUID.fromString(session));
    }

    private ResultActions complete(String bank, String segment) throws Exception {
        return mockMvc.perform(post("/api/v1/bank-sessions/{b}/segments/{s}/complete", bank, segment));
    }

    private ResultActions finish(String bank) throws Exception {
        return mockMvc.perform(post("/api/v1/bank-sessions/{b}/finish", bank));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
