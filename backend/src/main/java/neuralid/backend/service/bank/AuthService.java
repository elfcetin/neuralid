package neuralid.backend.service.bank;

import neuralid.backend.db.BankAccount;
import neuralid.backend.db.BankAccountRepository;
import neuralid.backend.db.BankMode;
import neuralid.backend.db.ContentLanguage;
import neuralid.backend.db.ParticipantRepository;
import neuralid.backend.db.TaskSession;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

// Demo hesapları. Kullanıcı adının düz hâli ne saklanır ne loglanır.
@Service
public class AuthService {

    // Uzun ve karışık şifre daha çok tuş ve geçiş üretir: davranış daha ayırt edici olur
    static final int MIN_PASSWORD_LENGTH = 10;
    static final int MAX_PASSWORD_LENGTH = 64;
    // BCrypt yalnızca ilk 72 baytı kullanır (Türkçe harfler 2 bayt)
    static final int MAX_PASSWORD_BYTES = 72;

    private final BankAccountRepository accountRepository;
    private final ParticipantRepository participantRepository;
    private final BankSessionService bankSessionService;
    private final PasswordEncoder passwordEncoder;

    public AuthService(BankAccountRepository accountRepository,
                       ParticipantRepository participantRepository,
                       BankSessionService bankSessionService,
                       PasswordEncoder passwordEncoder) {
        this.accountRepository = accountRepository;
        this.participantRepository = participantRepository;
        this.bankSessionService = bankSessionService;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public UUID register(String username, String password, String actorCode, Boolean consentGiven) {
        return register(username, password, actorCode, consentGiven, false);
    }

    // synthetic: simüle katılımcı. Yetki denetimi çağıranda (AuthController: X-Admin-Token). Gerçek ve
    // sentetik veri karışmasın: katılımcı satırı başka işaretle zaten varsa SYNTHETIC_MISMATCH.
    @Transactional
    public UUID register(String username, String password, String actorCode, Boolean consentGiven,
                         boolean synthetic) {
        return register(username, password, actorCode, consentGiven, synthetic, ContentLanguage.TR);
    }

    // language: testlerin içerik dili (V14), hesapla birlikte sabitlenir; arayüz dilinden gelir
    @Transactional
    public UUID register(String username, String password, String actorCode, Boolean consentGiven,
                         boolean synthetic, ContentLanguage language) {
        requireConsent(consentGiven);
        if (!ParticipantIds.isValid(username)) {
            throw new BankException(BankError.VALIDATION, "username must match ^[A-Z0-9-]{2,20}$");
        }
        if (!isAcceptablePassword(password)) {
            throw new BankException(BankError.VALIDATION, "password must be " + MIN_PASSWORD_LENGTH + "-"
                    + MAX_PASSWORD_LENGTH + " characters, at most " + MAX_PASSWORD_BYTES
                    + " bytes and contain a letter and a digit");
        }
        if (!ParticipantIds.normalize(username).equals(ParticipantIds.normalize(actorCode))) {
            throw new BankException(BankError.ACTOR_MISMATCH, "Only the account owner can register");
        }

        UUID participantId = ParticipantIds.of(username);
        if (accountRepository.existsById(participantId)) {
            throw usernameTaken();
        }
        participantRepository.insertIfAbsent(participantId, consentGiven, synthetic);
        if (participantRepository.findSynthetic(participantId).orElse(false) != synthetic) {
            throw syntheticMismatch();
        }
        participantRepository.recordConsent(participantId, consentGiven);
        try {
            accountRepository.saveAndFlush(new BankAccount(participantId, passwordEncoder.encode(password), language));
        } catch (DataIntegrityViolationException e) {
            // Aynı anda gelen ikinci kayıt isteği
            throw usernameTaken();
        }
        return participantId;
    }

    // Şifreyi doğrular; bank oturumunu ve LOGIN segmentini açar. consentGiven klavyedeki kişinin
    // (actorCode) onay ekranında verdiği onaydır.
    @Transactional
    public TaskSession login(String username, String password, String actorCode, Boolean consentGiven, BankMode mode) {
        return login(username, password, actorCode, consentGiven, mode, false);
    }

    // skipStroop: renk görme güçlüğü bildirildi, oturumda Stroop açılmaz (bank_session.stroop_skipped)
    @Transactional
    public TaskSession login(String username, String password, String actorCode, Boolean consentGiven, BankMode mode,
                             boolean skipStroop) {
        requireConsent(consentGiven);
        if (username == null || password == null || mode == null || !ParticipantIds.isValid(actorCode)) {
            throw new BankException(BankError.VALIDATION,
                    "username, password, mode and a valid actorCode are required");
        }
        BankAccount account = ParticipantIds.isValid(username)
                ? accountRepository.findById(ParticipantIds.of(username)).orElse(null)
                : null;
        if (account == null || exceedsBcryptLimit(password)
                || !passwordEncoder.matches(password, account.getPasswordHash())) {
            throw new BankException(BankError.INVALID_CREDENTIALS, "Invalid username or password");
        }

        // Gerçek ve sentetik veri aynı oturumda karışmaz: sentetik hesaba yalnızca var olan sentetik
        // katılımcı, gerçek hesaba yalnızca gerçek katılımcı (ya da yeni, gerçek sayılan kişi) girer
        UUID actorId = ParticipantIds.of(actorCode);
        boolean accountSynthetic = participantRepository.findSynthetic(account.getParticipantId()).orElse(false);
        boolean actorSynthetic = participantRepository.findSynthetic(actorId).orElse(false);
        if (accountSynthetic != actorSynthetic) {
            throw syntheticMismatch();
        }

        // Saldırgan rolündeki kişinin kendi hesabı olmayabilir: katılımcı satırı burada oluşur
        participantRepository.recordConsent(actorId, consentGiven);
        return bankSessionService.open(account.getParticipantId(), actorId, mode, skipStroop);
    }

    private static void requireConsent(Boolean consentGiven) {
        if (!Boolean.TRUE.equals(consentGiven)) {
            throw new BankException(BankError.CONSENT_REQUIRED, "consentGiven must be true");
        }
    }

    // Kayıt kuralı: uzunluk (karakter, code point olarak), BCrypt bayt sınırı, en az bir harf ve bir rakam.
    // Harf: Unicode harf (Türkçe dahil); rakam: 0–9 dahil Unicode ondalık rakam.
    static boolean isAcceptablePassword(String password) {
        if (password == null) {
            return false;
        }
        int length = password.codePointCount(0, password.length());
        return length >= MIN_PASSWORD_LENGTH && length <= MAX_PASSWORD_LENGTH && !exceedsBcryptLimit(password)
                && password.codePoints().anyMatch(Character::isLetter)
                && password.codePoints().anyMatch(Character::isDigit);
    }

    private static boolean exceedsBcryptLimit(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }

    private static BankException syntheticMismatch() {
        return new BankException(BankError.SYNTHETIC_MISMATCH, "Real and synthetic participants cannot be mixed");
    }

    private static BankException usernameTaken() {
        return new BankException(BankError.USERNAME_TAKEN, "Account already exists");
    }
}
