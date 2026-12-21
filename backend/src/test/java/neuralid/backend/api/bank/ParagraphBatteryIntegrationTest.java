package neuralid.backend.api.bank;

import neuralid.backend.service.bank.ParticipantIds;
import neuralid.backend.service.extraction.ParagraphFeatureExtractor;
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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Paragraf testinin ayrıntıları, yalnızca paragraflı bir bataryayla (LOGIN → PARAGRAPH, ağırlıklar 0,4 / 0,6;
 * fare testleri 0). Diğer ayarlar application.properties'teki gibi (SMS kapalı). Tam varsayılan batarya
 * (paragraf + üç fare testi) MouseBatteryIntegrationTest'te. Ayrı {@value #SCHEMA} şemasında; geliştirme
 * verisine dokunmaz.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=${neuralid.test.jdbc-url}?currentSchema=" + ParagraphBatteryIntegrationTest.SCHEMA,
        "spring.flyway.default-schema=" + ParagraphBatteryIntegrationTest.SCHEMA,
        "spring.flyway.schemas=" + ParagraphBatteryIntegrationTest.SCHEMA,
        "spring.flyway.clean-disabled=false",
        "neuralbank.battery.tests=PARAGRAPH",
        "neuralbank.risk.weights.LOGIN=0.4",
        "neuralbank.risk.weights.PARAGRAPH=0.6",
        // application.properties fare testlerine ağırlık verir; bu batarya onları içermez
        "neuralbank.risk.weights.MOUSE_TARGET=0",
        "neuralbank.risk.weights.MOUSE_SLIDER=0",
        "neuralbank.risk.weights.MOUSE_TRACE=0",
        "neuralbank.risk.weights.DIGIT_CODE=0",
        "neuralbank.risk.weights.STROOP=0"
})
@AutoConfigureMockMvc
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParagraphBatteryIntegrationTest {

    static final String SCHEMA = "paragraph_battery_test";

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
    void migrationLeavesOnlyLoginAndParagraphActiveAndKeepsLegacyRows() {
        assertEquals(List.of("LOGIN", "PARAGRAPH"), jdbc.queryForList(
                "SELECT task_type FROM task WHERE active AND task_type IN ('LOGIN', 'DASHBOARD', 'TRANSFER', 'PARAGRAPH')"
                        + " AND (language IS NULL OR language = 'TR') ORDER BY task_type", String.class));
        // Eski satırlar silinmez, yalnızca pasif
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM task WHERE NOT active AND task_type IN ('DASHBOARD', 'TRANSFER')", Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version = '10' AND success", Integer.class));
    }

    // Batarya: LOGIN → PARAGRAPH. Paragraf metni segment açılışında gelir (tek kaynak task.content).
    @Test
    void batteryIsLoginThenParagraph() throws Exception {
        JsonNode login = login(register(), "COLLECTION");
        assertEquals("[\"PARAGRAPH\"]", login.path("tests").toString());
        assertEquals(false, login.path("stepUpEnabled").asBoolean());
        String bank = login.path("bankSessionId").asString();

        complete(bank, login.path("loginSegment").path("sessionId").asString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("ALLOW"))
                .andExpect(jsonPath("$.nextSegment").value("PARAGRAPH"))
                .andExpect(jsonPath("$.sessionCompleted").value(false));

        JsonNode paragraph = openParagraph(bank);
        assertEquals(jdbc.queryForObject("SELECT content FROM task WHERE task_type = 'PARAGRAPH' AND active AND language = 'TR'",
                String.class), paragraph.path("content").asString());
        assertTrue(paragraph.path("content").asString().startsWith("sisli bir kış akşamı"));
        assertEquals("tr", paragraph.path("language").asString());

        complete(bank, paragraph.path("sessionId").asString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextSegment").isEmpty())
                .andExpect(jsonPath("$.sessionCompleted").value(true));
        assertEquals("COMPLETED", statusOf(bank));
    }

    // V14: İngilizce kayıtlı hesap İngilizce paragrafı alır; dil hesapla sabit, Türkçe hesap Türkçe kalır.
    // İngilizce paragrafın özellikleri fiziksel tuştan çıkarılır (Türkçe kategorisi yok).
    @Test
    void englishAccountGetsTheEnglishParagraph() throws Exception {
        String code = register("en");
        assertEquals("EN", jdbc.queryForObject(
                "SELECT language FROM bank_account WHERE participant_id = ?", String.class, ownerOf(code)));
        JsonNode login = login(code, "COLLECTION");
        String bank = login.path("bankSessionId").asString();
        complete(bank, login.path("loginSegment").path("sessionId").asString()).andExpect(status().isOk());

        JsonNode paragraph = openParagraph(bank);
        assertEquals(ParagraphFeatureExtractor.TEXT_EN, paragraph.path("content").asString());
        assertEquals("en", paragraph.path("language").asString());
        assertEquals(ParagraphFeatureExtractor.TEXT_EN, jdbc.queryForObject(
                "SELECT content FROM task WHERE task_type = 'PARAGRAPH' AND active AND language = 'EN'", String.class));

        // Bilinmeyen dil kodu Türkçe sayılır
        String other = register("de");
        assertEquals("TR", jdbc.queryForObject(
                "SELECT language FROM bank_account WHERE participant_id = ?", String.class, ownerOf(other)));
    }

    private static UUID ownerOf(String code) {
        return ParticipantIds.of(code);
    }

    // Arayüz akışı: giriş → paragraf → "Bitir". İki modda da oturum COMPLETED olur ve admin panelinde
    // "Tamamlandı" görünür.
    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION", "DEMO"})
    void loginParagraphThenFinishCompletesTheSession(String mode) throws Exception {
        JsonNode login = login(register(), mode);
        String bank = login.path("bankSessionId").asString();
        String segment = login.path("loginSegment").path("sessionId").asString();

        // LOGIN gönderilmeden Bitir oturumu kapatmaz
        expectError(finish(bank), 409, "SESSION_NOT_FINISHED");
        assertEquals("ACTIVE", statusOf(bank));

        ResultActions completed = complete(bank, segment).andExpect(status().isOk())
                .andExpect(jsonPath("$.nextSegment").value("PARAGRAPH"));
        if (mode.equals("COLLECTION")) {
            completed.andExpect(jsonPath("$.profileStatus").value("ENROLLING"))
                    .andExpect(jsonPath("$.enrolledCount").value(1));
        }
        // Paragraf gönderilmeden Bitir oturumu kapatmaz
        String paragraph = openParagraph(bank).path("sessionId").asString();
        expectError(finish(bank), 409, "SESSION_NOT_FINISHED");
        complete(bank, paragraph).andExpect(status().isOk()).andExpect(jsonPath("$.sessionCompleted").value(true));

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
                .andExpect(jsonPath("$.segments[0].status").value("PROCESSED"))
                .andExpect(jsonPath("$.segments[1].segment").value("PARAGRAPH"))
                .andExpect(jsonPath("$.segments[1].status").value("PROCESSED"))
                // Paragraf özeti: yakın / orta / uzak geçiş, uzak/yakın oranı, hata oranı; girişte özet yok
                .andExpect(jsonPath("$.segments[0].summary.length()").value(0))
                .andExpect(jsonPath("$.segments[1].summary.length()").value(5))
                .andExpect(jsonPath("$.segments[1].summary[2].label").value("Uzak tuş geçişi (ort.)"))
                .andExpect(jsonPath("$.segments[1].summary[2].unit").value("ms"))
                .andExpect(jsonPath("$.segments[1].summary[4].label").value("Hata oranı"));
    }

    // Paragraf alanına yapıştırma denemesi: istemci engeller ama PASTE kaydedilir → PASTE_IN_TEST. Ham tuşlar
    // paragraf özelliklerine (para_) dönüşür.
    @Test
    void paragraphPasteFiresTheRuleAndFeaturesAreExtracted() throws Exception {
        JsonNode login = login(register(), "DEMO");
        String bank = login.path("bankSessionId").asString();
        complete(bank, login.path("loginSegment").path("sessionId").asString()).andExpect(status().isOk());
        String paragraph = openParagraph(bank).path("sessionId").asString();

        StringBuilder events = new StringBuilder("""
                {"eventType":"FOCUS","timestamp":1000,"value":"paragraph","sequenceNo":0},
                {"eventType":"PASTE","timestamp":1100,"value":"paragraph:318","sequenceNo":1}""");
        String typed = "sisli bir";
        int seq = 2;
        long t = 1500;
        for (int i = 0; i < typed.length(); i++) {
            String key = String.valueOf(typed.charAt(i));
            events.append(",\n{\"eventType\":\"KEYSTROKE\",\"timestamp\":%d,\"value\":\"%s\",\"sequenceNo\":%d}"
                    .formatted(t, key, seq++));
            events.append(",\n{\"eventType\":\"KEY_UP\",\"timestamp\":%d,\"value\":\"%s\",\"sequenceNo\":%d}"
                    .formatted(t + 90 + (i % 3) * 15, key, seq++));
            t += 160 + (i % 4) * 35;
        }
        postJson("/api/v1/logs/sync", "{\"sessionID\":\"%s\",\"events\":[%s]}".formatted(paragraph, events))
                .andExpect(status().isAccepted());

        complete(bank, paragraph)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.risk.reasons[?(@.rule == 'PASTE_IN_TEST')]").exists());
        assertEquals("{PASTE_IN_TEST}", jdbc.queryForObject(
                "SELECT rules_fired::text FROM risk_assessment WHERE session_id = ?", String.class, UUID.fromString(paragraph)));

        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM interaction_event
                WHERE session_id = ? AND event_type = 'PASTE' AND value = 'paragraph:318'""",
                Integer.class, UUID.fromString(paragraph)));
        // Ham tuşlardan paragraf özellikleri: düzeltme yok, basılı tutma ve kelime sonu geçişi ölçüldü
        assertEquals(0.0, feature(paragraph, "para_correctionCount"));
        assertTrue(feature(paragraph, "para_dwellMeanMs") > 0);
        assertTrue(feature(paragraph, "para_flight_LETTER_SPACE") > 0);
        // Türkçe Q kategorileri ve hata oranı: "sisli bir" metnin başıyla aynı
        assertTrue(feature(paragraph, "para_digraphFarMeanMs") > 0);
        assertEquals(0.0, feature(paragraph, "para_errorsPer100"));
    }

    // Profil 5 COLLECTION oturumundan (giriş + paragraf), her biri Bitir ile COMPLETED. Kişinin eski metinle
    // kurulmuş (özellik adları farklı) bir PARAGRAPH profili vardır: kullanılmaz, yeni metnin 5 oturumundan
    // yeniden kurulur ve eskisinin yerine yazılır. 6. oturumda (DEMO)
    // paragraf belirgin yavaş yazılır: toplam risk iki segmentin ağırlıklı ortalamasıdır (LOGIN 0,4, PARAGRAPH 0,6).
    // Girişte olay yok, profili de olaysız: giriş segment riski 0; yalnızca paragraf sayılsaydı toplam
    // paragrafın riskine eşit olurdu.
    @Test
    void sessionRiskCombinesLoginAndParagraph() throws Exception {
        String owner = register();
        for (int i = 0; i < 5; i++) {
            JsonNode body = runSession(owner, "COLLECTION", paragraphEvents(1.0, i * 4));
            assertEquals(i + 1, body.path("enrolledCount").asInt());
            assertEquals("ENROLLING", body.path("profileStatus").asString()); // 5. oturum profile girer
            if (i == 0) {
                jdbc.update("""
                        INSERT INTO participant_profile (participant_id, task_type, feature_names, means, mads, session_ids)
                        VALUES (?, 'PARAGRAPH', ARRAY['para_flight_ı_m'], ARRAY[100.0], ARRAY[10.0], ARRAY[]::uuid[])""",
                        ownerId());
            }
        }
        // Eski profilin yerine yeni metnin özellikleriyle kurulan profil
        List<String> profileNames = jdbc.queryForList(
                "SELECT unnest(feature_names) FROM participant_profile WHERE participant_id = ? AND task_type = 'PARAGRAPH'",
                String.class, ownerId());
        assertTrue(profileNames.contains("para_digraphFarMeanMs"));
        assertTrue(!profileNames.contains("para_flight_ı_m"));

        JsonNode login = login(owner, "DEMO");
        String bank = login.path("bankSessionId").asString();
        String loginSegment = login.path("loginSegment").path("sessionId").asString();
        complete(bank, loginSegment).andExpect(status().isOk())
                .andExpect(jsonPath("$.profileStatus").value("SCORED"));
        String paragraph = openParagraph(bank).path("sessionId").asString();
        sync(paragraph, paragraphEvents(2.5, 0));
        JsonNode done = json.readTree(complete(bank, paragraph)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileStatus").value("SCORED"))
                .andExpect(jsonPath("$.sessionCompleted").value(true))
                .andReturn().getResponse().getContentAsString());
        finish(bank).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));

        Map<String, Object> l = assessment(loginSegment);
        Map<String, Object> p = assessment(paragraph);
        assertEquals("SCORED", l.get("profile_status"));
        assertEquals("SCORED", p.get("profile_status"));
        assertEquals(0, ((Number) l.get("segment_risk")).intValue());
        int paragraphRisk = ((Number) p.get("segment_risk")).intValue();
        assertTrue(paragraphRisk > 100, "paragraf profilden uzak olmalı: " + paragraphRisk);
        assertEquals(0, ((Number) p.get("rule_points")).intValue());

        int expected = (int) Math.round((0.4 * 0 + 0.6 * paragraphRisk) / (0.4 + 0.6));
        assertEquals(expected, ((Number) p.get("risk_score")).intValue());
        assertEquals(expected, done.path("risk").path("score").asInt());
        assertTrue(expected < paragraphRisk);
        assertEquals(0.4, jdbc.queryForObject("SELECT (config->'risk'->'weights'->>'LOGIN')::float8 FROM risk_assessment"
                + " WHERE session_id = ?", Double.class, UUID.fromString(paragraph)));
        assertEquals(0.6, jdbc.queryForObject("SELECT (config->'risk'->'weights'->>'PARAGRAPH')::float8 FROM risk_assessment"
                + " WHERE session_id = ?", Double.class, UUID.fromString(paragraph)));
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
                .andExpect(jsonPath("$.sessionCompleted").value(false));
        mockMvc.perform(get("/api/v1/bank-sessions/{b}/risk", bank))
                .andExpect(jsonPath("$.action").value("STEP_UP"));

        expectError(mockMvc.perform(post("/api/v1/bank-sessions/{b}/step-up", bank)), 409, "STEP_UP_DISABLED");
        expectError(postJson("/api/v1/bank-sessions/" + bank + "/step-up/verify",
                "{\"challengeId\":\"" + UUID.randomUUID() + "\",\"code\":\"123456\"}"), 409, "STEP_UP_DISABLED");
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

    private String register() throws Exception {
        return register(null);
    }

    // language: içerik dili ("en"); null: alan gönderilmez (varsayılan Türkçe)
    private String register(String language) throws Exception {
        String code = "D" + CODES.incrementAndGet() + "-X";
        String lang = language == null ? "" : ",\"language\":\"" + language + "\"";
        postJson("/api/v1/auth/register", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true%s}"""
                .formatted(code, PASSWORD, code, lang)).andExpect(status().isCreated());
        return code;
    }

    private JsonNode login(String code, String mode) throws Exception {
        return json.readTree(postJson("/api/v1/auth/login", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true,"mode":"%s"}"""
                .formatted(code, PASSWORD, code, mode))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    // En son açılan paragraf segmentinin katılımcısı (hesap sahibi)
    private UUID ownerId() {
        return jdbc.queryForObject("""
                SELECT ts.participant_id FROM task_session ts JOIN task t USING (task_id)
                WHERE t.task_type = 'PARAGRAPH' ORDER BY ts.started_at DESC LIMIT 1""", UUID.class);
    }

    // Giriş (olaysız) → paragraf (verilen olaylar) → Bitir; paragraf kapanışının cevabı
    private JsonNode runSession(String owner, String mode, String paragraphEvents) throws Exception {
        JsonNode login = login(owner, mode);
        String bank = login.path("bankSessionId").asString();
        complete(bank, login.path("loginSegment").path("sessionId").asString()).andExpect(status().isOk());
        String paragraph = openParagraph(bank).path("sessionId").asString();
        sync(paragraph, paragraphEvents);
        JsonNode body = json.readTree(complete(bank, paragraph).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        finish(bank).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        return body;
    }

    // Paragrafın ilk 60 karakteri ham tuşlarla. scale: basılı tutma ve tuşlar arası sürelerin çarpanı,
    // jitter: oturumlar arası küçük kayma (ms). Süreler değişken: BOT_TYPING tetiklenmez.
    private String paragraphEvents(double scale, int jitter) {
        String text = jdbc.queryForObject("SELECT content FROM task WHERE task_type = 'PARAGRAPH' AND active AND language = 'TR'",
                String.class).substring(0, 60);
        StringBuilder events = new StringBuilder(
                "{\"eventType\":\"FOCUS\",\"timestamp\":1000,\"value\":\"paragraph\",\"sequenceNo\":0}");
        int seq = 1;
        long t = 1500;
        int[] codePoints = text.codePoints().toArray();
        for (int i = 0; i < codePoints.length; i++) {
            String key = new String(Character.toChars(codePoints[i]));
            long hold = Math.round((70 + (i * 13) % 40 + jitter) * scale);
            events.append(",{\"eventType\":\"KEYSTROKE\",\"timestamp\":%d,\"value\":\"%s\",\"sequenceNo\":%d}"
                    .formatted(t, key, seq++));
            events.append(",{\"eventType\":\"KEY_UP\",\"timestamp\":%d,\"value\":\"%s\",\"sequenceNo\":%d}"
                    .formatted(t + hold, key, seq++));
            t += Math.round((140 + (i * 37) % 90 + jitter) * scale);
        }
        return events.toString();
    }

    private void sync(String segment, String events) throws Exception {
        postJson("/api/v1/logs/sync", "{\"sessionID\":\"" + segment + "\",\"events\":[" + events + "]}")
                .andExpect(status().isAccepted());
    }

    private Map<String, Object> assessment(String session) {
        return jdbc.queryForMap("SELECT profile_status, segment_risk, rule_points, risk_score FROM risk_assessment"
                + " WHERE session_id = ?", UUID.fromString(session));
    }

    private double feature(String session, String name) {
        return jdbc.queryForObject("""
                SELECT features[array_position(feature_names, ?)] FROM behavior_vector WHERE session_id = ?""",
                Double.class, name, UUID.fromString(session));
    }

    private JsonNode openParagraph(String bank) throws Exception {
        return json.readTree(postJson("/api/v1/bank-sessions/" + bank + "/segments", "{\"segment\":\"PARAGRAPH\"}")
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
