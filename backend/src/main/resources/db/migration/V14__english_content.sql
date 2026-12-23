-- İngilizce sürüm: arayüz İngilizce olabilir, testlerin içeriği hesabın dilindedir (docs/PLAN.md, "İngilizce").
-- İçerik dili hesaba bağlıdır: kayıtta arayüz dilinden gelir, değişmez. Profil görev sürümüne bağlı olduğu için
-- (VerificationService) bir kişinin oturumları hep aynı dildeki görevi yapar; diller karışmaz.

-- 1. Hesabın içerik dili. Var olan hesaplar Türkçe.
ALTER TABLE bank_account ADD COLUMN language VARCHAR(2) NOT NULL DEFAULT 'TR';
ALTER TABLE bank_account ADD CONSTRAINT chk_bank_account_language CHECK (language IN ('TR', 'EN'));

-- 2. Görevin dili: dile bağlı görevlerde (PARAGRAPH, STROOP) TR ya da EN; dilden bağımsızlarda (giriş, kod,
--    fare testleri) NULL. Etkin görev seçimi: hesabın dilindeki satır, yoksa dilsiz satır (TaskRepository).
ALTER TABLE task ADD COLUMN language VARCHAR(2) NULL;
ALTER TABLE task ADD CONSTRAINT chk_task_language CHECK (language IS NULL OR language IN ('TR', 'EN'));
UPDATE task SET language = 'TR' WHERE task_type IN ('PARAGRAPH', 'STROOP');

-- 3. İngilizce görevler. Paragraf: ParagraphFeatureExtractor.TEXT_EN ile aynı (testler denetler); klavye
--    kategorileri fiziksel tuştan (PhysicalKeyboard). Stroop: aynı dizi ve tuşlar (D F J K), kelimeler RED GREEN
--    BLUE YELLOW (frontend stroop.js); çıkarıcı dilden bağımsız, ayrı satır yalnızca profiller karışmasın diye.
INSERT INTO task (task_id, task_type, difficulty, content, correct_answer, active, language) VALUES
    ('aaaaaaaa-0000-0000-0000-000000000015', 'PARAGRAPH', 1,
     'a misty winter evening falls on the old castle and a small lamp is lit. on a wooden pier an aging fisherman quietly unrolls his rope, and his cat sleeps soundly on a warm stone. a patterned rug hangs above the castle gate. a traveller from the capital walks slowly along the steep road to explore the ancient walls. as the night unfolds the calm harbour sinks into a deep silence.', 'DONE', true, 'EN'),
    ('aaaaaaaa-0000-0000-0000-000000000016', 'STROOP', 1, 'Stroop EN (sequence 2, 24 trials)', 'DONE', true, 'EN');
