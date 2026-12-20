-- Adım 5: kod girişi (DIGIT_CODE) ve Stroop (STROOP) bataryaya giriyor.
-- Eski satırlar değişmez; yalnızca CHECK listeleri genişler ve iki görev satırı eklenir.

-- 1. Segment tipleri
ALTER TABLE task DROP CONSTRAINT chk_task_type;
ALTER TABLE task ADD CONSTRAINT chk_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER',
     'PARAGRAPH', 'MOUSE_TARGET', 'MOUSE_SLIDER', 'MOUSE_TRACE', 'DIGIT_CODE', 'STROOP'));

ALTER TABLE participant_profile DROP CONSTRAINT chk_profile_task_type;
ALTER TABLE participant_profile ADD CONSTRAINT chk_profile_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER',
     'PARAGRAPH', 'MOUSE_TARGET', 'MOUSE_SLIDER', 'MOUSE_TRACE', 'DIGIT_CODE', 'STROOP'));

ALTER TABLE session_verification DROP CONSTRAINT chk_verification_task_type;
ALTER TABLE session_verification ADD CONSTRAINT chk_verification_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER',
     'PARAGRAPH', 'MOUSE_TARGET', 'MOUSE_SLIDER', 'MOUSE_TRACE', 'DIGIT_CODE', 'STROOP'));

-- 2. Stroop'un olayları (frontend bank/tests/stroop/recorder). Tuşlar KEYSTROKE / KEY_UP ile.
ALTER TABLE interaction_event DROP CONSTRAINT chk_event_type;
ALTER TABLE interaction_event ADD CONSTRAINT chk_event_type CHECK (event_type IN
    ('KEYSTROKE', 'DELETION', 'PAUSE', 'MOUSE_CLICK', 'KEY_UP', 'MOUSE_MOVE', 'MOUSE_DOWN', 'MOUSE_UP',
     'FOCUS', 'PASTE',
     'MOUSE_DEVICE', 'POINTER_TYPE', 'POINTER_MOVE', 'POINTER_DOWN', 'POINTER_UP',
     'TARGET_SHOWN', 'TARGET_HIT', 'TARGET_MISS',
     'SLIDER_TARGET', 'SLIDER_GRAB', 'SLIDER_RELEASE', 'SLIDER_CONFIRM',
     'TRACE_START', 'TRACE_OFF_PATH', 'TRACE_BACK', 'TRACE_RELEASE', 'TRACE_END',
     'STROOP_STIMULUS', 'STROOP_RESPONSE', 'STROOP_TIMEOUT'));

-- 3. Görevler. Kodlar herkes için aynı; tek kaynak DigitCodeFeatureExtractor.CODES, istemci buradaki kopyayı
--    segment açılırken alır (ikisi aynı olmalı: DigitCodeFeatureExtractorTest). Stroop dizisi frontend'de
--    (stroop.js), sunucu olayların değerinden okur. Kodlar ya da dizi değişirse yeni bir satır açılır, bu
--    satır pasifleşir (paragraf metni gibi, V10).
INSERT INTO task (task_id, task_type, difficulty, content, correct_answer, active) VALUES
    ('aaaaaaaa-0000-0000-0000-000000000009', 'DIGIT_CODE', 1, '736431 215208 544060 983744 281287 989645', 'DONE', true),
    ('aaaaaaaa-0000-0000-0000-000000000010', 'STROOP', 1, 'Stroop (dizi 1)', 'DONE', true);
