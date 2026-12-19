-- Davranışsal test bataryasının ilk testi: tasarlanmış paragraf yazma (PARAGRAPH).
--
-- Katılımcı aşağıdaki paragrafı tek bir alana yazar. Metnin tek kaynağı
-- ParagraphFeatureExtractor.TEXT; burada istemciye verilmek üzere kopyası durur (segment açılınca
-- cevaptaki content). İkisi aynı olmalı: ParagraphFeatureExtractorTest denetler. Metin değişirse yeni
-- bir migration ile güncellenir ve mevcut PARAGRAPH profilleri geçersiz olur.
--
-- Testin bir oturuma girmesi yapılandırmayla olur (neuralbank.battery.tests ve risk ağırlığı).

ALTER TABLE task DROP CONSTRAINT chk_task_type;
ALTER TABLE task ADD CONSTRAINT chk_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER',
     'PARAGRAPH'));

ALTER TABLE participant_profile DROP CONSTRAINT chk_profile_task_type;
ALTER TABLE participant_profile ADD CONSTRAINT chk_profile_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER',
     'PARAGRAPH'));

ALTER TABLE session_verification DROP CONSTRAINT chk_verification_task_type;
ALTER TABLE session_verification ADD CONSTRAINT chk_verification_task_type CHECK (task_type IN
    ('LOGIC', 'MATH', 'PUZZLE', 'TYPING', 'MOUSE', 'CODE_ENTRY', 'LOGIN', 'DASHBOARD', 'TRANSFER',
     'PARAGRAPH'));

INSERT INTO task (task_id, task_type, difficulty, content, correct_answer, active) VALUES
    ('aaaaaaaa-0000-0000-0000-000000000004', 'PARAGRAPH', 1,
     'Sabah erkenden kalkıp pencereyi açtım. Hava serin, sokaklar henüz sessizdi. Kahvemi alıp balkona çıktım ve karşıdaki ağaçlara baktım. Kuşlar dallarda ötüyor, çocuklar okula doğru yürüyordu. Bugün işler yoğun olacak ama acele etmeden, adım adım ilerlemek en iyisi. Akşam da annemle kısa bir yürüyüş yapmayı planlıyorum.',
     'DONE', true);
