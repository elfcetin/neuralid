-- Yeni görev tipleri (TYPING, MOUSE, CODE_ENTRY), slider için MOUSE_DOWN/MOUSE_UP olayları
-- ve yeni görev havuzu. V2 görevleri silinmez (eski oturumlar onlara bağlı); active = false
-- ile yeni seçimlerin dışında kalır.

ALTER TABLE task DROP CONSTRAINT task_task_type_check;
ALTER TABLE task ADD CONSTRAINT chk_task_type
    CHECK (task_type IN ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY'));

ALTER TABLE participant_profile DROP CONSTRAINT participant_profile_task_type_check;
ALTER TABLE participant_profile ADD CONSTRAINT chk_profile_task_type
    CHECK (task_type IN ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY'));

ALTER TABLE session_verification DROP CONSTRAINT session_verification_task_type_check;
ALTER TABLE session_verification ADD CONSTRAINT chk_verification_task_type
    CHECK (task_type IN ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY'));

ALTER TABLE interaction_event DROP CONSTRAINT chk_event_type;
ALTER TABLE interaction_event ADD CONSTRAINT chk_event_type
    CHECK (event_type IN ('KEYSTROKE', 'DELETION', 'PAUSE', 'MOUSE_CLICK', 'KEY_UP', 'MOUSE_MOVE',
                          'MOUSE_DOWN', 'MOUSE_UP'));

-- Yeni seçimde kullanılacak görevler
ALTER TABLE task ADD COLUMN active BOOLEAN NOT NULL DEFAULT true;

UPDATE task SET active = false WHERE task_id IN (
    '11111111-1111-1111-1111-111111111101',
    '11111111-1111-1111-1111-111111111102',
    '22222222-2222-2222-2222-222222222201',
    '22222222-2222-2222-2222-222222222202',
    '33333333-3333-3333-3333-333333333301',
    '33333333-3333-3333-3333-333333333302'
);

INSERT INTO task (task_id, task_type, difficulty, content, correct_answer) VALUES
    -- LOGIC: diziyi tamamlama
    ('44444444-4444-4444-4444-444444444401', 'LOGIC', 2, 'Diziyi tamamlayın: 1, 4, 9, 16, ?', '25'),
    ('44444444-4444-4444-4444-444444444402', 'LOGIC', 2, 'Diziyi tamamlayın: 2, 6, 12, 20, ?', '30'),
    ('44444444-4444-4444-4444-444444444403', 'LOGIC', 2, 'Diziyi tamamlayın: 1, 3, 6, 10, ?', '15'),
    ('44444444-4444-4444-4444-444444444404', 'LOGIC', 3, 'Diziyi tamamlayın: 3, 5, 9, 17, ?', '33'),
    ('44444444-4444-4444-4444-444444444405', 'LOGIC', 3, 'Diziyi tamamlayın: 1, 2, 4, 7, 11, ?', '16'),
    -- MATH
    ('55555555-5555-5555-5555-555555555501', 'MATH', 2, '(8 × 6) + 17 = ?', '65'),
    ('55555555-5555-5555-5555-555555555502', 'MATH', 2, '(9 × 7) − 18 = ?', '45'),
    ('55555555-5555-5555-5555-555555555503', 'MATH', 2, '(72 ÷ 6) + 29 = ?', '41'),
    ('55555555-5555-5555-5555-555555555504', 'MATH', 2, '(6 × 12) − 25 = ?', '47'),
    ('55555555-5555-5555-5555-555555555505', 'MATH', 2, '(56 ÷ 7) + 38 = ?', '46'),
    -- PUZZLE (PuzzleView: grid / match)
    ('66666666-6666-6666-6666-666666666601', 'PUZZLE', 1, '{"type":"grid","size":2,"cells":[5,10,15,null]}', '20'),
    ('66666666-6666-6666-6666-666666666602', 'PUZZLE', 1, '{"type":"grid","size":3,"cells":[1,2,3,4,5,6,7,8,null]}', '9'),
    ('66666666-6666-6666-6666-666666666603', 'PUZZLE', 2, '{"type":"grid","size":3,"cells":[2,4,8,3,6,12,4,8,null]}', '16'),
    ('66666666-6666-6666-6666-666666666604', 'PUZZLE', 2, '{"type":"match","pairs":[["A","1"],["C","3"],["E","?"]]}', '5'),
    ('66666666-6666-6666-6666-666666666605', 'PUZZLE', 2, '{"type":"match","pairs":[["2","4"],["3","9"],["5","?"]]}', '25'),
    -- TYPING: her oturumda aynı sabit metin; cevap birebir eşleşirse doğru
    ('77777777-7777-7777-7777-777777777701', 'TYPING', 1, 'Bugün hava güzel, yarın da sınavım var.', 'Bugün hava güzel, yarın da sınavım var.'),
    -- MOUSE: kare alanda yüzde koordinatlı 8 hedef (sırayla), yarıçap alan kenarının %'si; ardından slider
    ('88888888-8888-8888-8888-888888888801', 'MOUSE', 1,
     '{"radius":5,"targets":[{"id":"target-0","x":15,"y":20},{"id":"target-1","x":80,"y":25},{"id":"target-2","x":45,"y":75},{"id":"target-3","x":20,"y":85},{"id":"target-4","x":85,"y":80},{"id":"target-5","x":50,"y":15},{"id":"target-6","x":10,"y":50},{"id":"target-7","x":70,"y":50}]}',
     'DONE'),
    -- CODE_ENTRY: onay ekranındaki katılımcı kodu yazımı (kodun kendisi kaydedilmez)
    ('99999999-9999-9999-9999-999999999901', 'CODE_ENTRY', 1, 'Katılımcı kodu girişi', 'DONE');
