-- NeuralBank: sayfa başına segment (LOGIN, DASHBOARD, TRANSFER), demo hesabı, bank oturumu,
-- segment sonu risk kararı ve simüle SMS doğrulaması.
--
-- Segment = görev tipi: her segment bir task satırı. Böylece task_session, behavior_vector,
-- participant_profile ve session_verification değişmeden segment başına çalışır.
-- Eski görev tipleri CHECK'lerde kalır (eski oturumlar onlara bağlı); görevleri active = false.

-- 1. Segment tipleri
ALTER TABLE task DROP CONSTRAINT chk_task_type;
ALTER TABLE task ADD CONSTRAINT chk_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER'));

ALTER TABLE participant_profile DROP CONSTRAINT chk_profile_task_type;
ALTER TABLE participant_profile ADD CONSTRAINT chk_profile_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER'));

ALTER TABLE session_verification DROP CONSTRAINT chk_verification_task_type;
ALTER TABLE session_verification ADD CONSTRAINT chk_verification_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER'));

UPDATE task SET active = false;

INSERT INTO task (task_id, task_type, difficulty, content, correct_answer, active) VALUES
    ('aaaaaaaa-0000-0000-0000-000000000001', 'LOGIN',     1, 'NeuralBank giriş',     'DONE', true),
    ('aaaaaaaa-0000-0000-0000-000000000002', 'DASHBOARD', 1, 'NeuralBank ana sayfa', 'DONE', true),
    ('aaaaaaaa-0000-0000-0000-000000000003', 'TRANSFER',  1, 'NeuralBank transfer',  'DONE', true);

-- 2. Yeni olay tipleri: FOCUS (value = alan id'si), PASTE (value = "<alan>:<karakter sayısı>")
ALTER TABLE interaction_event DROP CONSTRAINT chk_event_type;
ALTER TABLE interaction_event ADD CONSTRAINT chk_event_type CHECK (event_type IN
    ('KEYSTROKE', 'DELETION', 'PAUSE', 'MOUSE_CLICK', 'KEY_UP', 'MOUSE_MOVE', 'MOUSE_DOWN', 'MOUSE_UP',
     'FOCUS', 'PASTE'));

-- 3. Demo hesabı. Kullanıcı adı (katılımcı kodu) saklanmaz: participant_id = UUIDv5(kod).
-- Şifre yalnızca bcrypt hash olarak.
CREATE TABLE bank_account (
    participant_id UUID PRIMARY KEY REFERENCES participant (participant_id),
    password_hash  VARCHAR(100) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 4. Bir giriş ziyareti = bir bank oturumu.
-- account_id: iddia edilen kimlik (hesap sahibi). actor_id: klavyedeki gerçek kişi (onay ekranında
-- kendi kodunu yazar). genuine = false olan oturumlar saldırgan denemesidir ve profile girmez.
CREATE TABLE bank_session (
    bank_session_id UUID PRIMARY KEY,
    account_id      UUID        NOT NULL REFERENCES bank_account (participant_id),
    actor_id        UUID        NOT NULL REFERENCES participant (participant_id),
    genuine         BOOLEAN GENERATED ALWAYS AS (account_id = actor_id) STORED,
    mode            VARCHAR(12) NOT NULL CHECK (mode IN ('COLLECTION', 'DEMO')),
    status          VARCHAR(12) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'COMPLETED', 'BLOCKED', 'ABANDONED')),
    step_up_passed  BOOLEAN     NOT NULL DEFAULT false,
    transfer_status VARCHAR(16) NULL CHECK (transfer_status IN ('COMPLETED', 'PENDING_STEP_UP', 'BLOCKED')),
    started_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    ended_at        TIMESTAMPTZ NULL
);
CREATE INDEX ix_bank_session_started ON bank_session (started_at DESC);

-- 5. Segment = task_session; eski satırlarda NULL. Bir bank oturumunda her segment bir kez.
ALTER TABLE task_session ADD COLUMN bank_session_id UUID NULL REFERENCES bank_session (bank_session_id);
CREATE UNIQUE INDEX uq_segment_per_bank_session ON task_session (bank_session_id, task_id)
    WHERE bank_session_id IS NOT NULL;

-- 6. Her segment sonunda risk kararı. COLLECTION modunda da yazılır, yalnızca uygulanmaz.
CREATE TABLE risk_assessment (
    session_id      UUID PRIMARY KEY REFERENCES task_session (session_id),
    bank_session_id UUID             NOT NULL REFERENCES bank_session (bank_session_id),
    segment         VARCHAR(20)      NOT NULL,
    profile_status  VARCHAR(12)      NOT NULL CHECK (profile_status IN ('ENROLLING', 'SCORED', 'UNSCORED')),
    behavior_score  DOUBLE PRECISION NULL,  -- Scaled Manhattan; ENROLLING'de NULL
    segment_risk    INT              NULL CHECK (segment_risk BETWEEN 0 AND 1000),
    rule_points     INT              NOT NULL DEFAULT 0,
    risk_score      INT              NOT NULL CHECK (risk_score BETWEEN 0 AND 1000),  -- bu segmentten sonraki birikimli değer
    action          VARCHAR(10)      NOT NULL CHECK (action IN ('ALLOW', 'STEP_UP', 'BLOCK')),
    rules_fired     TEXT[]           NOT NULL DEFAULT '{}',
    reasons         JSONB            NOT NULL,  -- [{kind, feature|rule, contribution|points, text, …}]
    config          JSONB            NOT NULL,  -- kullanılan eşikler ve kural puanları
    created_at      TIMESTAMPTZ      NOT NULL DEFAULT now()
);
CREATE INDEX ix_risk_bank_session ON risk_assessment (bank_session_id);

-- 7. Simüle SMS (gerçek SMS yok; kod istemciye döner)
CREATE TABLE step_up_challenge (
    challenge_id    UUID PRIMARY KEY,
    bank_session_id UUID        NOT NULL REFERENCES bank_session (bank_session_id),
    code            CHAR(6)     NOT NULL,
    attempts        INT         NOT NULL DEFAULT 0,
    expires_at      TIMESTAMPTZ NOT NULL,
    verified_at     TIMESTAMPTZ NULL
);
