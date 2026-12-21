-- Adım 4, Aşama B1: fare testleri (hedef tıklama, slider, çizgi takibi) bataryaya giriyor.
-- Eski satırlar ve sütunlar değişmez; yalnızca CHECK listeleri genişler, yeni görev satırları ve
-- bank_session'a cihaz bilgisi eklenir.

-- 1. Segment tipleri
ALTER TABLE task DROP CONSTRAINT chk_task_type;
ALTER TABLE task ADD CONSTRAINT chk_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER',
     'PARAGRAPH', 'MOUSE_TARGET', 'MOUSE_SLIDER', 'MOUSE_TRACE'));

ALTER TABLE participant_profile DROP CONSTRAINT chk_profile_task_type;
ALTER TABLE participant_profile ADD CONSTRAINT chk_profile_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER',
     'PARAGRAPH', 'MOUSE_TARGET', 'MOUSE_SLIDER', 'MOUSE_TRACE'));

ALTER TABLE session_verification DROP CONSTRAINT chk_verification_task_type;
ALTER TABLE session_verification ADD CONSTRAINT chk_verification_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER',
     'PARAGRAPH', 'MOUSE_TARGET', 'MOUSE_SLIDER', 'MOUSE_TRACE'));

-- 2. Fare testlerinin olayları (frontend bank/tests/mouse/recorder.js). Konumlar test alanına göre 0–1.
ALTER TABLE interaction_event DROP CONSTRAINT chk_event_type;
ALTER TABLE interaction_event ADD CONSTRAINT chk_event_type CHECK (event_type IN
    ('KEYSTROKE', 'DELETION', 'PAUSE', 'MOUSE_CLICK', 'KEY_UP', 'MOUSE_MOVE', 'MOUSE_DOWN', 'MOUSE_UP',
     'FOCUS', 'PASTE',
     'MOUSE_DEVICE', 'POINTER_TYPE', 'POINTER_MOVE', 'POINTER_DOWN', 'POINTER_UP',
     'TARGET_SHOWN', 'TARGET_HIT', 'TARGET_MISS',
     'SLIDER_TARGET', 'SLIDER_GRAB', 'SLIDER_RELEASE', 'SLIDER_CONFIRM',
     'TRACE_START', 'TRACE_OFF_PATH', 'TRACE_BACK', 'TRACE_RELEASE', 'TRACE_END'));

-- 3. Görevler. Düzen (hedefler, slider değerleri, çizgi yolu) herkes için aynıdır ve koddadır
--    (backend MouseLayout = frontend mouse.js). Düzen değişirse yeni bir satır açılır, bu satır pasifleşir
--    (paragraf metni gibi, V10).
INSERT INTO task (task_id, task_type, difficulty, content, correct_answer, active) VALUES
    ('aaaaaaaa-0000-0000-0000-000000000006', 'MOUSE_TARGET', 1, 'Hedef tıklama (düzen 1)', 'DONE', true),
    ('aaaaaaaa-0000-0000-0000-000000000007', 'MOUSE_SLIDER', 1, 'Slider (düzen 1)', 'DONE', true),
    ('aaaaaaaa-0000-0000-0000-000000000008', 'MOUSE_TRACE', 1, 'Çizgi takibi (düzen 1)', 'DONE', true);

-- 4. Oturumun cihaz bilgisi: ilk fare testinin MOUSE_DEVICE olayından. Fare testi yapılmamış (ya da eski)
--    oturumlarda NULL.
ALTER TABLE bank_session ADD COLUMN input_device VARCHAR(10) NULL
    CHECK (input_device IN ('mouse', 'trackpad', 'unknown'));
ALTER TABLE bank_session ADD COLUMN screen_width INT NULL CHECK (screen_width >= 0);
ALTER TABLE bank_session ADD COLUMN screen_height INT NULL CHECK (screen_height >= 0);
ALTER TABLE bank_session ADD COLUMN device_pixel_ratio DOUBLE PRECISION NULL CHECK (device_pixel_ratio > 0);
