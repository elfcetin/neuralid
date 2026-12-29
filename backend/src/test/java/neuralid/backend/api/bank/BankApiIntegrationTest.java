package neuralid.backend.api.bank;

import neuralid.backend.service.bank.ParticipantIds;
import neuralid.backend.service.risk.RiskBackfillService;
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
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Oturum API'si uçtan uca: HTTP → servis → gerçek PostgreSQL. Geliştirme verisine dokunmaz: her şey
 * ayrı {@value #SCHEMA} şemasında çalışır, şema baştan kurulur ve sonunda silinir. Her test kendi
 * katılımcı kodlarını kullanır.
 *
 * <p>Batarya burada iki testle çalışır: henüz gerçek test yok, bu yüzden extractor'ı hazır olan eski DASHBOARD
 * ve TRANSFER tipleri test yerine geçer (V7'nin pasifleştirdiği task satırları yalnızca bu şemada yeniden
 * açılır). Sıra, ağırlıklar, PASTE_IN_TEST ve oturumun tamamlanması tipe bağlı değildir. SMS doğrulaması
 * kodu silinmediği için burada açılarak sınanır. Varsayılan ayarlar (yalnızca LOGIN, SMS kapalı):
 * {@link BatteryDefaultsIntegrationTest}.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=${neuralid.test.jdbc-url}?currentSchema=" + BankApiIntegrationTest.SCHEMA,
        "spring.flyway.default-schema=" + BankApiIntegrationTest.SCHEMA,
        "spring.flyway.schemas=" + BankApiIntegrationTest.SCHEMA,
        "spring.flyway.clean-disabled=false",
        "neuralid.verification.enroll-sessions=3",
        "neuralbank.admin.token=" + BankApiIntegrationTest.ADMIN_TOKEN,
        "neuralbank.battery.tests=DASHBOARD,TRANSFER",
        "neuralbank.risk.weights.LOGIN=0.35",
        "neuralbank.risk.weights.DASHBOARD=0.15",
        "neuralbank.risk.weights.TRANSFER=0.5",
        // application.properties PARAGRAPH=0.6 verir; bu test eski bataryayı kullanır
        "neuralbank.risk.weights.PARAGRAPH=0",
        "neuralbank.risk.weights.MOUSE_TARGET=0",
        "neuralbank.risk.weights.MOUSE_SLIDER=0",
        "neuralbank.risk.weights.MOUSE_TRACE=0",
        "neuralbank.risk.weights.DIGIT_CODE=0",
        "neuralbank.risk.weights.STROOP=0",
        "neuralbank.step-up.enabled=true"
})
@AutoConfigureMockMvc
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BankApiIntegrationTest {

    static final String SCHEMA = "neuralbank_test";
    static final String ADMIN_TOKEN = "test-admin-token";

    private static final String PASSWORD = "demo-şifre-1";
    private static final AtomicInteger CODES = new AtomicInteger();

    @TestConfiguration
    static class CleanSchema {
        @Bean
        FlywayMigrationStrategy cleanTestSchema() {
            return flyway -> {
                // clean yalnızca test şemasında çalışabilir
                assertEquals(List.of(SCHEMA), List.of(flyway.getConfiguration().getSchemas()));
                flyway.clean();
                flyway.migrate();
                // Test yerine geçen iki tip (sınıf açıklaması)
                new JdbcTemplate(flyway.getConfiguration().getDataSource()).update(
                        "UPDATE " + SCHEMA + ".task SET active = true WHERE task_type IN ('DASHBOARD', 'TRANSFER')");
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private RiskBackfillService backfill;

    private final ObjectMapper json = new ObjectMapper();

    @AfterAll
    void dropSchema() {
        jdbc.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
    }

    // --- Ana senaryo -----------------------------------------------------------

    @Test
    void registerLoginAndTestsProduceVectorsAndVerifications() throws Exception {
        String owner = register();

        JsonNode login = login(owner, owner, "COLLECTION");
        assertEquals("[\"DASHBOARD\",\"TRANSFER\"]", login.path("tests").toString());
        assertTrue(login.path("stepUpEnabled").asBoolean());
        String bank = login.path("bankSessionId").asString();
        String loginSegment = login.path("loginSegment").path("sessionId").asString();
        assertEquals("LOGIN", login.path("loginSegment").path("segment").asString());
        assertTrue(login.path("loginSegment").path("startedAt").asString().endsWith("Z"));

        sync(loginSegment, """
                {"eventType":"FOCUS","timestamp":1000,"value":"password","sequenceNo":0},
                {"eventType":"KEYSTROKE","timestamp":1100,"value":"LETTER","sequenceNo":1},
                {"eventType":"KEY_UP","timestamp":1190,"value":"LETTER","sequenceNo":2},
                {"eventType":"PASTE","timestamp":1300,"value":"password:12","sequenceNo":3}""");
        complete(bank, loginSegment)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.segment").value("LOGIN"))
                .andExpect(jsonPath("$.profileStatus").value("ENROLLING"))
                .andExpect(jsonPath("$.enrolledCount").value(1))
                .andExpect(jsonPath("$.requiredSessions").value(3))
                .andExpect(jsonPath("$.action").value("ALLOW"))
                .andExpect(jsonPath("$.risk").isEmpty())
                .andExpect(jsonPath("$.nextSegment").value("DASHBOARD"))
                .andExpect(jsonPath("$.sessionCompleted").value(false))
                .andExpect(jsonPath("$.length()").value(9))
                .andExpect(jsonPath("$.profile").isEmpty());

        String dashboard = startSegment(bank, "DASHBOARD");
        complete(bank, dashboard)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextSegment").value("TRANSFER"))
                .andExpect(jsonPath("$.sessionCompleted").value(false));
        assertEquals("ACTIVE", text("SELECT status FROM bank_session WHERE bank_session_id = ?", bank));
        String transfer = startSegment(bank, "TRANSFER");
        complete(bank, transfer)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("ALLOW"))
                .andExpect(jsonPath("$.risk").isEmpty())
                .andExpect(jsonPath("$.nextSegment").isEmpty())
                .andExpect(jsonPath("$.sessionCompleted").value(true));

        // Cevap döndüğünde satırlar hazır: işlem eşzamanlı
        for (String segment : List.of(loginSegment, dashboard, transfer)) {
            assertEquals("PROCESSED", text("SELECT status FROM task_session WHERE session_id = ?", segment));
            assertEquals(1, count("SELECT count(*) FROM behavior_vector WHERE session_id = ?", segment));
            assertEquals("ENROLLING", text("SELECT status FROM session_verification WHERE session_id = ?", segment));
        }
        assertEquals(90.0, feature(loginSegment, "pwd_dwellMeanMs"));
        assertEquals(1.0, feature(loginSegment, "pasteCount"));
        assertEquals("COMPLETED", text("SELECT status FROM bank_session WHERE bank_session_id = ?", bank));
        assertEquals(null, text("SELECT transfer_status FROM bank_session WHERE bank_session_id = ?", bank));
        expectError(startSegmentRequest(bank, "TRANSFER"), 409, "BANK_SESSION_CLOSED");
    }

    // --- Profile giren oturumlar -------------------------------------------------

    @Test
    void profileIsBuiltOnlyFromGenuineCollectionSessions() throws Exception {
        String owner = register();
        String attacker = newCode();     // hesabı yok, yalnızca kendi kodu var
        List<UUID> genuine = new ArrayList<>();

        genuine.add(visitLogin(owner, owner, "COLLECTION", "ENROLLING", 1));
        visitLogin(owner, attacker, "COLLECTION", "ENROLLING", 1);       // saldırgan: sayılmaz
        visitLogin(owner, owner, "DEMO", "ENROLLING", 1);                // demo: sayılmaz
        genuine.add(visitLogin(owner, owner, "COLLECTION", "ENROLLING", 2));
        visitLogin(owner, attacker, "DEMO", "ENROLLING", 2);
        assertEquals(0, profiles(owner));
        genuine.add(visitLogin(owner, owner, "COLLECTION", "ENROLLING", 3));

        assertEquals(1, profiles(owner));
        UUID[] used = jdbc.queryForObject("SELECT session_ids FROM participant_profile WHERE participant_id = ?",
                (rs, i) -> (UUID[]) rs.getArray(1).getArray(), ParticipantIds.of(owner));
        assertEquals(genuine, List.of(used));

        // Profil varken hepsi skorlanır; saldırgan oturumu da hesap sahibinin profiliyle
        UUID attack = visitLogin(owner, attacker, "COLLECTION", "SCORED", 3);
        visitLogin(owner, owner, "DEMO", "SCORED", 3);
        visitLogin(owner, owner, "COLLECTION", "SCORED", 3);
        assertEquals(1, count("SELECT count(*) FROM session_verification WHERE score IS NOT NULL AND session_id = ?",
                attack.toString()));
        assertEquals(ParticipantIds.of(owner).toString(),
                text("SELECT participant_id::text FROM task_session WHERE session_id = ?", attack.toString()));
        assertEquals(0, profiles(attacker));
        assertEquals(1, profiles(owner));
    }

    @Test
    void genuineIsDerivedFromAccountAndActor() throws Exception {
        String owner = register();
        String attacker = newCode();

        String own = login(owner, " " + owner.toLowerCase() + " ", "COLLECTION").path("bankSessionId").asString();
        String other = login(owner, attacker, "DEMO").path("bankSessionId").asString();

        assertEquals("t", text("SELECT CASE WHEN genuine THEN 't' ELSE 'f' END FROM bank_session WHERE bank_session_id = ?", own));
        assertEquals("f", text("SELECT CASE WHEN genuine THEN 't' ELSE 'f' END FROM bank_session WHERE bank_session_id = ?", other));
        assertEquals("DEMO", text("SELECT mode FROM bank_session WHERE bank_session_id = ?", other));
        assertEquals(ParticipantIds.of(attacker).toString(),
                text("SELECT actor_id::text FROM bank_session WHERE bank_session_id = ?", other));
    }

    // --- Risk ----------------------------------------------------------------------

    private static final String PASTED_PASSWORD = """
            {"eventType":"FOCUS","timestamp":1000,"value":"password","sequenceNo":0},
            {"eventType":"PASTE","timestamp":1300,"value":"password:12","sequenceNo":1}""";
    private static final String PASTED_IBAN = """
            {"eventType":"FOCUS","timestamp":1000,"value":"iban","sequenceNo":0},
            {"eventType":"PASTE","timestamp":1300,"value":"iban:26","sequenceNo":1}""";

    // PASTED_IBAN + IBAN alanında 10 ms arayla robotik yazma
    private static String botIban() {
        StringBuilder events = new StringBuilder(PASTED_IBAN);
        for (int i = 0; i < 10; i++) {
            long down = 2000 + i * 40L;
            events.append("""
                    ,{"eventType":"KEYSTROKE","timestamp":%d,"value":"DIGIT","sequenceNo":%d},
                    {"eventType":"KEY_UP","timestamp":%d,"value":"DIGIT","sequenceNo":%d}"""
                    .formatted(down, 2 + 2 * i, down + 30, 3 + 2 * i));
        }
        return events.toString();
    }

    @Test
    void collectionModeRecordsTheDecisionButNeverAppliesIt() throws Exception {
        String owner = register();
        Visit visit = openUntilTransfer(owner, newCode(), "COLLECTION", PASTED_PASSWORD);
        sync(visit.transfer, botIban());

        complete(visit.bank, visit.transfer)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionCompleted").value(true))
                .andExpect(jsonPath("$.action").value("ALLOW"))
                .andExpect(jsonPath("$.risk").isEmpty());

        // 350 (LOGIN) + 150 (testte yapıştırma) + 400 (TRANSFER)
        assertEquals("BLOCK 900 550 {PASTE_IN_TEST,BOT_TYPING} ENROLLING", text("""
                SELECT concat_ws(' ', action, risk_score, rule_points, rules_fired, profile_status)
                FROM risk_assessment WHERE session_id = ?""", visit.transfer));
        assertEquals("800 350 3.0", text("""
                SELECT concat_ws(' ', config #>> '{risk,blockAt}', config #>> '{risk,rules,pastePassword,points}',
                    config ->> 'verificationThreshold')
                FROM risk_assessment WHERE session_id = ?""", visit.transfer));
        assertEquals(3, count("SELECT count(*) FROM risk_assessment WHERE bank_session_id = ?", visit.bank));
        assertEquals("COMPLETED", text("SELECT status FROM bank_session WHERE bank_session_id = ?", visit.bank));
    }

    // Demo sonucu son segmentin kararıdır; oturum yine tamamlanır (durdurulacak bir transfer yok)
    @Test
    void demoModeReportsTheFinalVerdict() throws Exception {
        String owner = register();
        Visit visit = openUntilTransfer(owner, owner, "DEMO", PASTED_PASSWORD);
        sync(visit.transfer, botIban());

        complete(visit.bank, visit.transfer)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionCompleted").value(true))
                .andExpect(jsonPath("$.action").value("BLOCK"))
                .andExpect(jsonPath("$.risk.score").value(900))
                .andExpect(jsonPath("$.risk.segmentScore").isEmpty())
                .andExpect(jsonPath("$.risk.reasons.length()").value(3))
                .andExpect(jsonPath("$.risk.reasons[0].kind").value("RULE"))
                .andExpect(jsonPath("$.risk.reasons[0].rule").value("PASTE_IN_TEST"))
                .andExpect(jsonPath("$.risk.reasons[0].points").value(150))
                .andExpect(jsonPath("$.risk.reasons[0].feature").doesNotExist())
                .andExpect(jsonPath("$.risk.reasons[2].textEn").value(org.hamcrest.Matchers.startsWith("Sign-in: The password was pasted, not typed")))
                // Önceki segmentte tetiklenen kural da kararın nedenidir
                .andExpect(jsonPath("$.risk.reasons[2].rule").value("PASTE_PASSWORD"))
                .andExpect(jsonPath("$.risk.reasons[2].segments[0]").value("LOGIN"));

        assertEquals("COMPLETED", text("SELECT status FROM bank_session WHERE bank_session_id = ?", visit.bank));
        assertEquals(null, text("SELECT transfer_status FROM bank_session WHERE bank_session_id = ?", visit.bank));
        risk(visit.bank).andExpect(jsonPath("$.action").value("BLOCK")).andExpect(jsonPath("$.score").value(900));
    }

    @Test
    void stepUpVerdictIsWaivedOnlyAfterAPassedSms() throws Exception {
        String owner = register();
        Visit visit = openUntilTransfer(owner, owner, "DEMO", PASTED_PASSWORD);
        sync(visit.transfer, PASTED_IBAN);
        complete(visit.bank, visit.transfer)        // 350 + 150 = 500: sınırda
                .andExpect(jsonPath("$.action").value("STEP_UP"))
                .andExpect(jsonPath("$.sessionCompleted").value(true));

        Visit verified = openUntilTransfer(owner, owner, "DEMO", PASTED_PASSWORD);
        jdbc.update("UPDATE bank_session SET step_up_passed = true WHERE bank_session_id = ?",
                UUID.fromString(verified.bank));
        sync(verified.transfer, PASTED_IBAN);
        complete(verified.bank, verified.transfer).andExpect(jsonPath("$.action").value("ALLOW"));
        assertEquals("STEP_UP", text("SELECT action FROM risk_assessment WHERE session_id = ?", verified.transfer));
    }

    // --- SMS doğrulaması -------------------------------------------------------------

    // Girişte şifre yapıştırma 350 + tereddüt 150 = 500 (STEP_UP); oturum açık kalır, sırada DASHBOARD var
    private static final String SUSPICIOUS_LOGIN = """
            {"eventType":"FOCUS","timestamp":1000,"value":"password","sequenceNo":0},
            {"eventType":"KEYSTROKE","timestamp":7000,"value":"LETTER","sequenceNo":1},
            {"eventType":"PASTE","timestamp":7300,"value":"password:12","sequenceNo":2}""";

    // SMS isteyen açık DEMO oturumu; bank oturumu id'si
    private String suspiciousLogin(String owner) throws Exception {
        JsonNode login = login(owner, owner, "DEMO");
        String bank = login.path("bankSessionId").asString();
        String loginSegment = login.path("loginSegment").path("sessionId").asString();
        sync(loginSegment, SUSPICIOUS_LOGIN);
        complete(bank, loginSegment)
                .andExpect(jsonPath("$.action").value("STEP_UP"))
                .andExpect(jsonPath("$.sessionCompleted").value(false));
        return bank;
    }

    private ResultActions stepUp(String bank) throws Exception {
        return mockMvc.perform(post("/api/v1/bank-sessions/{b}/step-up", bank));
    }

    private JsonNode challenge(String bank) throws Exception {
        return body(stepUp(bank).andExpect(status().isCreated()));
    }

    private ResultActions verifyCode(String bank, JsonNode challenge, String code) throws Exception {
        return postJson("/api/v1/bank-sessions/" + bank + "/step-up/verify",
                "{\"challengeId\":\"%s\",\"code\":\"%s\"}".formatted(challenge.path("challengeId").asString(), code));
    }

    private static String codeOf(JsonNode challenge) {
        return challenge.path("simulatedCode").asString();
    }

    private static String wrongCode(JsonNode challenge) {
        return codeOf(challenge).equals("000000") ? "000001" : "000000";
    }

    private ResultActions risk(String bank) throws Exception {
        return mockMvc.perform(get("/api/v1/bank-sessions/{b}/risk", bank));
    }

    @Test
    void correctCodeIsAskedOnlyOnce() throws Exception {
        String bank = suspiciousLogin(register());
        JsonNode challenge = challenge(bank);
        assertTrue(codeOf(challenge).matches("[0-9]{6}"));
        assertTrue(challenge.path("expiresAt").asString().endsWith("Z"));

        verifyCode(bank, challenge, codeOf(challenge))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.length()").value(1));

        assertEquals("ACTIVE", text("SELECT status FROM bank_session WHERE bank_session_id = ?", bank));
        assertEquals("true", text("SELECT step_up_passed::text FROM bank_session WHERE bank_session_id = ?", bank));
        complete(bank, startSegment(bank, "DASHBOARD"))
                .andExpect(jsonPath("$.action").value("ALLOW"))
                .andExpect(jsonPath("$.risk.score").value(500));
        // Kullanılmış kod
        expectError(verifyCode(bank, challenge, codeOf(challenge)), 410, "CHALLENGE_EXPIRED");
    }

    @Test
    void threeWrongCodesBlockTheSessionEvenAcrossNewCodes() throws Exception {
        String bank = suspiciousLogin(register());
        JsonNode first = challenge(bank);
        expectError(verifyCode(bank, first, wrongCode(first)), 422, "WRONG_CODE");
        verifyCode(bank, first, wrongCode(first)).andExpect(jsonPath("$.attemptsLeft").value(1));

        // Yeni kod deneme hakkını yenilemez
        JsonNode second = challenge(bank);
        expectError(verifyCode(bank, second, wrongCode(second)), 429, "TOO_MANY_ATTEMPTS");

        assertEquals("BLOCKED", text("SELECT status FROM bank_session WHERE bank_session_id = ?", bank));
        // Doğru kod artık işe yaramaz
        expectError(verifyCode(bank, second, codeOf(second)), 409, "BANK_SESSION_CLOSED");
        expectError(stepUp(bank), 409, "BANK_SESSION_CLOSED");
        expectError(startSegmentRequest(bank, "DASHBOARD"), 409, "BANK_SESSION_CLOSED");
        expectError(finish(bank), 409, "BANK_SESSION_CLOSED");
        assertEquals("BLOCKED", text("SELECT status FROM bank_session WHERE bank_session_id = ?", bank));
        risk(bank).andExpect(jsonPath("$.action").value("BLOCK")).andExpect(jsonPath("$.score").value(500));
    }

    @Test
    void expiredAndReplacedCodesAreRejectedWithoutCostingAnAttempt() throws Exception {
        String bank = suspiciousLogin(register());
        JsonNode expired = challenge(bank);
        jdbc.update("UPDATE step_up_challenge SET expires_at = now() - interval '1 second' WHERE challenge_id = ?",
                UUID.fromString(expired.path("challengeId").asString()));
        expectError(verifyCode(bank, expired, codeOf(expired)), 410, "CHALLENGE_EXPIRED");

        JsonNode replaced = challenge(bank);
        JsonNode current = challenge(bank);
        expectError(verifyCode(bank, replaced, codeOf(replaced)), 410, "CHALLENGE_EXPIRED");

        verifyCode(bank, current, wrongCode(current)).andExpect(jsonPath("$.attemptsLeft").value(2));
        verifyCode(bank, current, codeOf(current)).andExpect(status().isOk());
    }

    @Test
    void stepUpErrors() throws Exception {
        String owner = register();
        String bank = suspiciousLogin(owner);
        JsonNode challenge = challenge(bank);
        JsonNode other = challenge(suspiciousLogin(owner));

        expectError(verifyCode(bank, other, codeOf(other)), 404, "CHALLENGE_NOT_FOUND");
        expectError(verifyCode(bank, challenge, "12345"), 400, "VALIDATION");
        expectError(postJson("/api/v1/bank-sessions/" + bank + "/step-up/verify", "{}"), 400, "VALIDATION");
        expectError(stepUp(UUID.randomUUID().toString()), 404, "BANK_SESSION_NOT_FOUND");
        // attemptsLeft yalnızca WRONG_CODE'da
        stepUp(UUID.randomUUID().toString()).andExpect(jsonPath("$.attemptsLeft").doesNotExist());

        String collection = login(owner, owner, "COLLECTION").path("bankSessionId").asString();
        expectError(stepUp(collection), 409, "DEMO_ONLY");
        expectError(verifyCode(collection, challenge, codeOf(challenge)), 409, "DEMO_ONLY");
    }

    @Test
    void riskStatusFeedsTheDemoPanelAndIsHiddenInCollectionMode() throws Exception {
        String owner = register();
        JsonNode login = login(owner, owner, "DEMO");
        risk(login.path("bankSessionId").asString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").isEmpty())
                .andExpect(jsonPath("$.action").isEmpty())
                .andExpect(jsonPath("$.segments").isEmpty());

        String bank = suspiciousLogin(owner);
        risk(bank)
                .andExpect(jsonPath("$.score").value(500))
                .andExpect(jsonPath("$.action").value("STEP_UP"))
                .andExpect(jsonPath("$.stepUpPassed").value(false))
                .andExpect(jsonPath("$.transferStatus").doesNotExist())
                .andExpect(jsonPath("$.stepUpAt").value(500))
                .andExpect(jsonPath("$.blockAt").value(800))
                .andExpect(jsonPath("$.reasons.length()").value(2))
                .andExpect(jsonPath("$.segments.length()").value(1))
                .andExpect(jsonPath("$.segments[0].segment").value("LOGIN"))
                .andExpect(jsonPath("$.segments[0].rulePoints").value(500))
                .andExpect(jsonPath("$.segments[0].riskScore").value(500));
        JsonNode challenge = challenge(bank);
        verifyCode(bank, challenge, codeOf(challenge)).andExpect(status().isOk());
        risk(bank)
                .andExpect(jsonPath("$.action").value("ALLOW"))
                .andExpect(jsonPath("$.stepUpPassed").value(true))
                .andExpect(jsonPath("$.segments[0].action").value("STEP_UP"));

        String collection = login(owner, owner, "COLLECTION").path("bankSessionId").asString();
        expectError(risk(collection), 404, "BANK_SESSION_NOT_FOUND");
    }

    @Test
    void backfillRestoresAssessmentsAndIsIdempotent() throws Exception {
        String owner = register();
        for (int i = 0; i < 3; i++) {
            Visit v = openUntilTransfer(owner, owner, "COLLECTION");
            complete(v.bank, v.transfer).andExpect(status().isOk());
        }
        Visit attack = openUntilTransfer(owner, newCode(), "COLLECTION", PASTED_PASSWORD);
        sync(attack.transfer, botIban());
        complete(attack.bank, attack.transfer).andExpect(status().isOk());
        Visit demo = openUntilTransfer(owner, owner, "DEMO", PASTED_PASSWORD);
        String live = assessments(attack.bank);
        assertEquals("SCORED", text("SELECT profile_status FROM risk_assessment WHERE session_id = ?", attack.transfer));

        // Risk motorundan önce toplanmış oturum: karar yok, skor eski formülden
        jdbc.update("DELETE FROM risk_assessment WHERE bank_session_id IN (?, ?)",
                UUID.fromString(attack.bank), UUID.fromString(demo.bank));
        jdbc.update("UPDATE session_verification SET score = 0.1 WHERE session_id = ?", UUID.fromString(attack.transfer));

        RiskBackfillService.Result first = backfill.run();
        assertEquals(0, first.failed());
        assertEquals(3, first.changed());
        assertEquals(live, assessments(attack.bank));
        assertEquals(0, count("SELECT count(*) FROM risk_assessment WHERE bank_session_id = ?", demo.bank));

        String all = jdbc.queryForObject("SELECT string_agg(r::text, E'\n' ORDER BY session_id) FROM risk_assessment r", String.class);
        String scores = jdbc.queryForObject("SELECT string_agg(v::text, E'\n' ORDER BY session_id) FROM session_verification v", String.class);
        assertEquals(new RiskBackfillService.Result(first.segments(), 0, 0), backfill.run());
        assertEquals(all, jdbc.queryForObject("SELECT string_agg(r::text, E'\n' ORDER BY session_id) FROM risk_assessment r", String.class));
        assertEquals(scores, jdbc.queryForObject("SELECT string_agg(v::text, E'\n' ORDER BY session_id) FROM session_verification v", String.class));
    }

    // Bank oturumunun kararları, created_at hariç
    private String assessments(String bank) {
        return text("""
                SELECT string_agg((to_jsonb(r) - 'created_at')::text, '|' ORDER BY session_id)
                FROM risk_assessment r WHERE bank_session_id = ?""", bank);
    }

    // --- Kimlik ------------------------------------------------------------------

    @Test
    void registerStoresOnlyBcryptHash() throws Exception {
        String code = newCode();
        register(code.toLowerCase(), PASSWORD, code, true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.participantId").value(ParticipantIds.of(code).toString()))
                .andExpect(jsonPath("$.username").value(code));

        String hash = jdbc.queryForObject("SELECT password_hash FROM bank_account WHERE participant_id = ?",
                String.class, ParticipantIds.of(code));
        assertTrue(hash.startsWith("$2"));
        assertTrue(new BCryptPasswordEncoder().matches(PASSWORD, hash));
    }

    @Test
    void registerErrors() throws Exception {
        String code = register();

        expectError(register(code, PASSWORD, code, true), 409, "USERNAME_TAKEN");
        expectError(register(newCode(), PASSWORD, code, true), 403, "ACTOR_MISMATCH");
        expectError(register(newCode(), PASSWORD, code, false), 400, "CONSENT_REQUIRED");
        expectError(register("P", PASSWORD, "P", true), 400, "VALIDATION");
        String fresh = newCode();
        expectError(register(fresh, "12345", fresh, true), 400, "VALIDATION");
        expectError(register(fresh, "abcdefgh1", fresh, true), 400, "VALIDATION");      // 9 karakter
        expectError(register(fresh, "abcdefghij", fresh, true), 400, "VALIDATION");     // rakam yok
        expectError(register(fresh, "1234567890", fresh, true), 400, "VALIDATION");     // harf yok
        expectError(register(fresh, "x".repeat(64) + "1", fresh, true), 400, "VALIDATION");
        expectError(register(fresh, "ş".repeat(36) + "1", fresh, true), 400, "VALIDATION");   // 73 bayt > BCrypt sınırı
        register(fresh, "x".repeat(63) + "1", fresh, true).andExpect(status().isCreated());
        String other = newCode();
        register(other, "abcdefghi1", other, true).andExpect(status().isCreated());   // tam 10 karakter
    }

    @Test
    void loginErrors() throws Exception {
        String code = register();

        expectError(loginRequest(code, "yanlis-sifre", code, "COLLECTION"), 401, "INVALID_CREDENTIALS");
        expectError(loginRequest(newCode(), PASSWORD, code, "COLLECTION"), 401, "INVALID_CREDENTIALS");
        expectError(loginRequest(code, PASSWORD, "!", "COLLECTION"), 400, "VALIDATION");
        expectError(loginRequest(code, PASSWORD, code, "OTHER"), 400, "VALIDATION");
        expectError(postJson("/api/v1/auth/login", "{\"consentGiven\":true}"), 400, "VALIDATION");
    }

    @Test
    void loginWithoutConsentIsRejectedAndLeavesNoTrace() throws Exception {
        String owner = register();
        String attacker = newCode();
        String body = """
                {"username":"%s","password":"%s","actorCode":"%s","mode":"COLLECTION"%s}""";

        for (String consent : List.of(",\"consentGiven\":false", ",\"consentGiven\":null", "")) {
            expectError(postJson("/api/v1/auth/login", body.formatted(owner, PASSWORD, attacker, consent)),
                    400, "CONSENT_REQUIRED");
        }

        assertEquals(0, participants(attacker));
        assertEquals(0, count("SELECT count(*) FROM bank_session WHERE account_id = ?",
                ParticipantIds.of(owner).toString()));
    }

    @Test
    void consentIsWrittenFromTheRequest() throws Exception {
        String owner = register();
        assertEquals("true", consent(owner));

        // Hesabı olmayan kişi: satır girişte oluşur
        String attacker = newCode();
        login(owner, attacker, "COLLECTION");
        assertEquals("true", consent(attacker));

        // Önceden onaysız kalmış satır yeni onayla güncellenir
        String earlier = newCode();
        jdbc.update("INSERT INTO participant (participant_id, consent_given) VALUES (?, false)",
                ParticipantIds.of(earlier));
        login(owner, earlier, "COLLECTION");
        assertEquals("true", consent(earlier));

        // Onaysız kayıt katılımcı satırı bırakmaz
        String refused = newCode();
        expectError(register(refused, PASSWORD, refused, false), 400, "CONSENT_REQUIRED");
        assertEquals(0, participants(refused));
    }

    // --- Segment ve oturum durumları -----------------------------------------------

    @Test
    void segmentsOpenInOrderAndOnlyOnce() throws Exception {
        String owner = register();
        String bank = login(owner, owner, "COLLECTION").path("bankSessionId").asString();

        expectError(startSegmentRequest(bank, "TRANSFER"), 409, "SEGMENT_OUT_OF_ORDER");
        expectError(startSegmentRequest(bank, "LOGIN"), 400, "VALIDATION");
        expectError(startSegmentRequest(bank, "OTHER"), 400, "VALIDATION");
        startSegment(bank, "DASHBOARD");
        expectError(startSegmentRequest(bank, "DASHBOARD"), 409, "SEGMENT_OUT_OF_ORDER");
        expectError(startSegmentRequest(UUID.randomUUID().toString(), "DASHBOARD"), 404, "BANK_SESSION_NOT_FOUND");
    }

    @Test
    void completeErrors() throws Exception {
        String owner = register();
        JsonNode first = login(owner, owner, "COLLECTION");
        JsonNode second = login(owner, owner, "COLLECTION");
        String bank = first.path("bankSessionId").asString();
        String segment = first.path("loginSegment").path("sessionId").asString();

        expectError(complete(UUID.randomUUID().toString(), segment), 404, "BANK_SESSION_NOT_FOUND");
        expectError(complete(bank, UUID.randomUUID().toString()), 404, "SEGMENT_NOT_FOUND");
        // Başka bank oturumunun segmenti
        expectError(complete(second.path("bankSessionId").asString(), segment), 404, "SEGMENT_NOT_FOUND");
        complete(bank, segment).andExpect(status().isOk());
        expectError(complete(bank, segment), 409, "SEGMENT_NOT_ACTIVE");
    }

    // Banka senaryosunun uç noktaları kaldırıldı
    @Test
    void transferAndInstructionsEndpointsAreGone() throws Exception {
        String owner = register();
        Visit visit = openUntilTransfer(owner, owner, "COLLECTION");

        postJson("/api/v1/bank-sessions/" + visit.bank + "/transfer", "{\"sessionId\":\"" + visit.transfer + "\"}")
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/bank/instructions")).andExpect(status().isNotFound());
        assertEquals("STARTED", text("SELECT status FROM task_session WHERE session_id = ?", visit.transfer));
    }

    @Test
    void endAbandonsOpenSegmentsAndIsIdempotent() throws Exception {
        String owner = register();
        JsonNode login = login(owner, owner, "COLLECTION");
        String bank = login.path("bankSessionId").asString();
        String loginSegment = login.path("loginSegment").path("sessionId").asString();
        complete(bank, loginSegment).andExpect(status().isOk());
        String dashboard = startSegment(bank, "DASHBOARD");

        end(bank).andExpect(status().isNoContent());
        end(bank).andExpect(status().isNoContent());

        assertEquals("PROCESSED", text("SELECT status FROM task_session WHERE session_id = ?", loginSegment));
        assertEquals("ABANDONED", text("SELECT status FROM task_session WHERE session_id = ?", dashboard));
        assertEquals("ABANDONED", text("SELECT status FROM bank_session WHERE bank_session_id = ?", bank));
        assertEquals(1, count("SELECT count(*) FROM bank_session WHERE ended_at IS NOT NULL AND bank_session_id = ?", bank));
        expectError(startSegmentRequest(bank, "TRANSFER"), 409, "BANK_SESSION_CLOSED");
        expectError(complete(bank, dashboard), 409, "SEGMENT_NOT_ACTIVE");
        expectError(end(UUID.randomUUID().toString()), 404, "BANK_SESSION_NOT_FOUND");
    }

    @Test
    void endDoesNotChangeACompletedSession() throws Exception {
        String owner = register();
        Visit visit = openUntilTransfer(owner, owner, "DEMO");
        complete(visit.bank, visit.transfer).andExpect(status().isOk());

        end(visit.bank).andExpect(status().isNoContent());

        assertEquals("COMPLETED", text("SELECT status FROM bank_session WHERE bank_session_id = ?", visit.bank));
    }

    @Test
    void finishWaitsForEveryTestInTheBattery() throws Exception {
        String owner = register();
        Visit visit = openUntilTransfer(owner, owner, "COLLECTION");
        // Son test açık: Bitir oturumu kapatmaz
        expectError(finish(visit.bank), 409, "SESSION_NOT_FINISHED");
        assertEquals("ACTIVE", text("SELECT status FROM bank_session WHERE bank_session_id = ?", visit.bank));

        complete(visit.bank, visit.transfer).andExpect(jsonPath("$.sessionCompleted").value(true));
        finish(visit.bank).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    // --- Analist paneli -------------------------------------------------------------

    @Test
    void adminEndpointsRequireTheToken() throws Exception {
        for (String path : List.of("/api/v1/admin/sessions", "/api/v1/admin/sessions/" + UUID.randomUUID(),
                "/api/v1/admin/risk-config")) {
            expectError(mockMvc.perform(get(path)), 401, "ADMIN_TOKEN_INVALID");
            expectError(mockMvc.perform(get(path).header("X-Admin-Token", "wrong")), 401, "ADMIN_TOKEN_INVALID");
            expectError(mockMvc.perform(get(path).header("X-Admin-Token", "")), 401, "ADMIN_TOKEN_INVALID");
        }
    }

    // Saldırgan, COLLECTION: şifre yapıştırma, testte yapıştırma + robotik yazma → 900, BLOCK
    private Visit blockedAttack() throws Exception {
        Visit visit = openUntilTransfer(register(), newCode(), "COLLECTION", PASTED_PASSWORD);
        sync(visit.transfer, botIban());
        complete(visit.bank, visit.transfer).andExpect(status().isOk());
        return visit;
    }

    @Test
    void adminListsAndFiltersSessions() throws Exception {
        Visit attack = blockedAttack();
        String owner = register();
        String demo = login(owner, owner, "DEMO").path("bankSessionId").asString();

        JsonNode blocked = body(admin("/api/v1/admin/sessions?mode=COLLECTION&genuine=false&action=BLOCK&limit=200")
                .andExpect(status().isOk()));
        JsonNode row = null;
        for (JsonNode item : blocked.path("items")) {
            assertEquals("COLLECTION", item.path("mode").asString());
            assertFalse(item.path("genuine").asBoolean());
            assertEquals("BLOCK", item.path("finalAction").asString());
            if (item.path("bankSessionId").asString().equals(attack.bank)) {
                row = item;
            }
        }
        assertNotNull(row, "blocked attack is listed");
        assertEquals(900, row.path("finalRisk").asInt());
        assertEquals("COMPLETED", row.path("status").asString());
        assertEquals("[\"BOT_TYPING\",\"PASTE_IN_TEST\",\"PASTE_PASSWORD\"]", row.path("rulesFired").toString());
        assertTrue(row.path("startedAt").asString().endsWith("Z"));
        assertEquals(text("SELECT account_id::text FROM bank_session WHERE bank_session_id = ?", attack.bank),
                row.path("account").asString());
        assertNotEquals(row.path("account").asString(), row.path("actor").asString());

        // En yeni önce; karar yoksa son risk ve aksiyon null
        admin("/api/v1/admin/sessions?limit=1")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].bankSessionId").value(demo))
                .andExpect(jsonPath("$.items[0].genuine").value(true))
                .andExpect(jsonPath("$.items[0].finalRisk").isEmpty())
                .andExpect(jsonPath("$.items[0].finalAction").isEmpty())
                .andExpect(jsonPath("$.nextBefore").isNotEmpty());
        admin("/api/v1/admin/sessions?genuine=true&mode=COLLECTION&limit=200")
                .andExpect(jsonPath("$.items[?(@.bankSessionId == '%s')]".formatted(attack.bank)).isEmpty())
                .andExpect(jsonPath("$.items[?(@.bankSessionId == '%s')]".formatted(demo)).isEmpty());
        admin("/api/v1/admin/sessions?before=2000-01-01T00:00:00Z")
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.nextBefore").isEmpty());

        expectError(admin("/api/v1/admin/sessions?limit=0"), 400, "VALIDATION");
        expectError(admin("/api/v1/admin/sessions?limit=201"), 400, "VALIDATION");
        expectError(admin("/api/v1/admin/sessions?action=MAYBE"), 400, "VALIDATION");
    }

    @Test
    void adminSessionDetailShowsEverySegmentWithReasons() throws Exception {
        Visit attack = blockedAttack();

        admin("/api/v1/admin/sessions/" + attack.bank)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.bankSessionId").value(attack.bank))
                .andExpect(jsonPath("$.session.finalRisk").value(900))
                .andExpect(jsonPath("$.segments.length()").value(3))
                .andExpect(jsonPath("$.segments[0].segment").value("LOGIN"))
                .andExpect(jsonPath("$.segments[0].rulePoints").value(350))
                .andExpect(jsonPath("$.segments[0].riskScore").value(350))
                .andExpect(jsonPath("$.segments[0].eventCount").value(2))
                .andExpect(jsonPath("$.segments[1].segment").value("DASHBOARD"))
                .andExpect(jsonPath("$.segments[2].segment").value("TRANSFER"))
                .andExpect(jsonPath("$.segments[2].status").value("PROCESSED"))
                .andExpect(jsonPath("$.segments[2].profileStatus").value("ENROLLING"))
                .andExpect(jsonPath("$.segments[2].behaviorScore").isEmpty())
                .andExpect(jsonPath("$.segments[2].rulePoints").value(550))
                .andExpect(jsonPath("$.segments[2].riskScore").value(900))
                .andExpect(jsonPath("$.segments[2].action").value("BLOCK"))
                .andExpect(jsonPath("$.segments[2].eventCount").value(22))
                .andExpect(jsonPath("$.segments[2].rulesFired.length()").value(2))
                .andExpect(jsonPath("$.segments[2].reasons.length()").value(3))
                .andExpect(jsonPath("$.segments[2].reasons[2].rule").value("PASTE_PASSWORD"))
                .andExpect(jsonPath("$.segments[2].config.risk.blockAt").value(800));

        expectError(admin("/api/v1/admin/sessions/" + UUID.randomUUID()), 404, "BANK_SESSION_NOT_FOUND");
        expectError(admin("/api/v1/admin/sessions/not-a-uuid"), 400, "VALIDATION");
    }

    // Eski NeuralBank verisi (PASTE_IBAN kuralı, transfer durumu) panelde okunmaya devam eder
    @Test
    void adminStillReadsLegacyNeuralBankSessions() throws Exception {
        Visit legacy = blockedAttack();
        jdbc.update("UPDATE risk_assessment SET rules_fired = '{PASTE_IBAN,BOT_TYPING}' WHERE session_id = ?",
                UUID.fromString(legacy.transfer));
        // DEMO: backfill (aynı şemadaki başka test) DEMO kararlarına dokunmaz, elle yazılan eski değer kalır
        jdbc.update("""
                UPDATE bank_session SET transfer_status = 'BLOCKED', status = 'BLOCKED', mode = 'DEMO'
                WHERE bank_session_id = ?""", UUID.fromString(legacy.bank));

        admin("/api/v1/admin/sessions/" + legacy.bank)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.status").value("BLOCKED"))
                .andExpect(jsonPath("$.session.transferStatus").value("BLOCKED"))
                .andExpect(jsonPath("$.session.rulesFired[1]").value("PASTE_IBAN"))
                .andExpect(jsonPath("$.segments[2].segment").value("TRANSFER"))
                .andExpect(jsonPath("$.segments[2].rulesFired[0]").value("PASTE_IBAN"));
        admin("/api/v1/admin/sessions?mode=DEMO&limit=200")
                .andExpect(jsonPath("$.items[?(@.bankSessionId == '%s')].transferStatus".formatted(legacy.bank))
                        .value("BLOCKED"));
    }

    @Test
    void adminRiskConfigShowsTheActiveSettings() throws Exception {
        admin("/api/v1/admin/risk-config")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationThreshold").value(3.0))
                .andExpect(jsonPath("$.risk.stepUpAt").value(500))
                .andExpect(jsonPath("$.risk.blockAt").value(800))
                .andExpect(jsonPath("$.risk.monotonic").value(true))
                .andExpect(jsonPath("$.risk.rules.botTyping.points").value(400))
                .andExpect(jsonPath("$.risk.rules.pasteInTest.points").value(150))
                .andExpect(jsonPath("$.risk.weights.LOGIN").value(0.35))
                .andExpect(jsonPath("$.risk.weights.TRANSFER").value(0.5));
    }

    private ResultActions admin(String path) throws Exception {
        return mockMvc.perform(get(path).header("X-Admin-Token", ADMIN_TOKEN));
    }

    // --- Yardımcılar ---------------------------------------------------------------

    // transfer: sıradaki son testin (TRANSFER) açık segmenti
    private record Visit(String bank, String transfer) {
    }

    private static String newCode() {
        return "T" + CODES.incrementAndGet() + "-X";
    }

    private String register() throws Exception {
        String code = newCode();
        register(code, PASSWORD, code, true).andExpect(status().isCreated());
        return code;
    }

    private ResultActions register(String username, String password, String actor, boolean consent) throws Exception {
        return postJson("/api/v1/auth/register", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":%s}"""
                .formatted(username, password, actor, consent));
    }

    private ResultActions loginRequest(String username, String password, String actor, String mode) throws Exception {
        return postJson("/api/v1/auth/login", """
                {"username":"%s","password":"%s","actorCode":"%s","consentGiven":true,"mode":"%s"}"""
                .formatted(username, password, actor, mode));
    }

    private JsonNode login(String username, String actor, String mode) throws Exception {
        return body(loginRequest(username, PASSWORD, actor, mode).andExpect(status().isCreated()));
    }

    // Giriş yapar ve LOGIN segmentini kapatır; segmentin session_id'sini döner
    private UUID visitLogin(String account, String actor, String mode, String profileStatus, int enrolled)
            throws Exception {
        JsonNode login = login(account, actor, mode);
        String segment = login.path("loginSegment").path("sessionId").asString();
        complete(login.path("bankSessionId").asString(), segment)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileStatus").value(profileStatus))
                .andExpect(jsonPath("$.enrolledCount").value(enrolled))
                .andExpect(jsonPath("$.action").value("ALLOW"));
        return UUID.fromString(segment);
    }

    private Visit openUntilTransfer(String account, String actor, String mode) throws Exception {
        return openUntilTransfer(account, actor, mode, "");
    }

    private Visit openUntilTransfer(String account, String actor, String mode, String loginEvents) throws Exception {
        JsonNode login = login(account, actor, mode);
        String bank = login.path("bankSessionId").asString();
        if (!loginEvents.isEmpty()) {
            sync(login.path("loginSegment").path("sessionId").asString(), loginEvents);
        }
        complete(bank, login.path("loginSegment").path("sessionId").asString()).andExpect(status().isOk());
        complete(bank, startSegment(bank, "DASHBOARD")).andExpect(status().isOk());
        return new Visit(bank, startSegment(bank, "TRANSFER"));
    }

    private ResultActions startSegmentRequest(String bank, String segment) throws Exception {
        return postJson("/api/v1/bank-sessions/" + bank + "/segments", "{\"segment\":\"" + segment + "\"}");
    }

    private String startSegment(String bank, String segment) throws Exception {
        JsonNode body = body(startSegmentRequest(bank, segment)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.segment").value(segment))
                .andExpect(jsonPath("$.startedAt").isNotEmpty()));
        return body.path("sessionId").asString();
    }

    private ResultActions complete(String bank, String segment) throws Exception {
        return mockMvc.perform(post("/api/v1/bank-sessions/{b}/segments/{s}/complete", bank, segment));
    }

    private ResultActions finish(String bank) throws Exception {
        return mockMvc.perform(post("/api/v1/bank-sessions/{b}/finish", bank));
    }

    private ResultActions end(String bank) throws Exception {
        return mockMvc.perform(post("/api/v1/bank-sessions/{b}/end", bank));
    }

    private void sync(String segment, String events) throws Exception {
        postJson("/api/v1/logs/sync", "{\"sessionID\":\"" + segment + "\",\"events\":[" + events + "]}")
                .andExpect(status().isAccepted());
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private String text(String sql, String id) {
        return jdbc.queryForObject(sql, String.class, UUID.fromString(id));
    }

    private int count(String sql, String id) {
        return jdbc.queryForObject(sql, Integer.class, UUID.fromString(id));
    }

    private String consent(String code) {
        return text("SELECT consent_given::text FROM participant WHERE participant_id = ?",
                ParticipantIds.of(code).toString());
    }

    private int participants(String code) {
        return count("SELECT count(*) FROM participant WHERE participant_id = ?", ParticipantIds.of(code).toString());
    }

    private int profiles(String code) {
        return count("SELECT count(*) FROM participant_profile WHERE participant_id = ?",
                ParticipantIds.of(code).toString());
    }

    private double feature(String segment, String name) {
        return jdbc.queryForObject(
                "SELECT features[array_position(feature_names, ?)] FROM behavior_vector WHERE session_id = ?",
                Double.class, name, UUID.fromString(segment));
    }
}
