-- Kişi bazlı profil: bir katılımcının bir görev tipindeki ilk K PROCESSED oturumundan
-- özellik başına ortalama ve ortalama mutlak sapma. Oluşturulduktan sonra değişmez.
CREATE TABLE participant_profile (
                                     participant_id UUID               NOT NULL REFERENCES participant (participant_id),
                                     task_type      VARCHAR(20)        NOT NULL CHECK (task_type IN ('LOGIC', 'MATH', 'PUZZLE')),
                                     feature_names  TEXT[]             NOT NULL,
                                     means          DOUBLE PRECISION[] NOT NULL,
                                     mads           DOUBLE PRECISION[] NOT NULL,
                                     session_ids    UUID[]             NOT NULL,
                                     created_at     TIMESTAMPTZ        NOT NULL DEFAULT now(),
                                     PRIMARY KEY (participant_id, task_type)
);

-- Oturum başına doğrulama sonucu. ENROLLING: profil henüz yok ya da bu oturum profile girdi.
CREATE TABLE session_verification (
                                      session_id     UUID PRIMARY KEY REFERENCES task_session (session_id),
                                      participant_id UUID             NOT NULL REFERENCES participant (participant_id),
                                      task_type      VARCHAR(20)      NOT NULL CHECK (task_type IN ('LOGIC', 'MATH', 'PUZZLE')),
                                      status         VARCHAR(20)      NOT NULL CHECK (status IN ('ENROLLING', 'ACCEPTED', 'REJECTED')),
                                      enrolled_count INT              NOT NULL,
                                      score          DOUBLE PRECISION NULL,
                                      threshold      DOUBLE PRECISION NULL,
                                      created_at     TIMESTAMPTZ      NOT NULL DEFAULT now()
);
