-- Adım 7: testler kısalıyor (oturum ~6–7 dk) ve Stroop renk görme güçlüğünde atlanabiliyor.
-- Eski satırlar silinmez: kısalan testlerin eski görev satırları pasifleşir, yeni sürümler yeni satırdır
-- (paragraf metni gibi, V10). Eski oturumlar hangi sürümü yaptıklarını korur; profil, görevin güncel
-- sürümündeki oturumlarla yeniden kurulur (VerificationService).

-- 1. Kısalan testler: kod girişi 6 → 4 kod, hedef tıklama 15 → 10 hedef, slider 5 → 3 deneme,
--    Stroop 40 → 24 asıl deneme. Çizgi takibi, paragraf ve LOGIN değişmez.
UPDATE task SET active = false
WHERE task_id IN ('aaaaaaaa-0000-0000-0000-000000000006',   -- MOUSE_TARGET, düzen 1
                  'aaaaaaaa-0000-0000-0000-000000000007',   -- MOUSE_SLIDER, düzen 1
                  'aaaaaaaa-0000-0000-0000-000000000009',   -- DIGIT_CODE, 6 kod
                  'aaaaaaaa-0000-0000-0000-000000000010');  -- STROOP, dizi 1

-- Kodlar: tek kaynak DigitCodeFeatureExtractor.CODES (ikisi aynı olmalı: DigitCodeFeatureExtractorTest).
-- Hedefler ve slider değerleri: frontend mouse.js = backend MouseLayout (düzen 1'in ilk 10 hedefi ve ilk
-- 3 değeri). Stroop dizisi frontend stroop.js'te.
INSERT INTO task (task_id, task_type, difficulty, content, correct_answer, active) VALUES
    ('aaaaaaaa-0000-0000-0000-000000000011', 'DIGIT_CODE', 1, '909235 018335 486254 126774', 'DONE', true),
    ('aaaaaaaa-0000-0000-0000-000000000012', 'MOUSE_TARGET', 1, 'Hedef tıklama (düzen 2, 10 hedef)', 'DONE', true),
    ('aaaaaaaa-0000-0000-0000-000000000013', 'MOUSE_SLIDER', 1, 'Slider (düzen 2, 3 deneme)', 'DONE', true),
    ('aaaaaaaa-0000-0000-0000-000000000014', 'STROOP', 1, 'Stroop (dizi 2, 24 deneme)', 'DONE', true);

-- 2. Stroop'u atlama: onay ekranında "Renk görme güçlüğüm var" seçildiyse oturumda Stroop açılmaz,
--    puanlanmaz; ağırlığı diğer segmentlere oranlı dağılır. Eski oturumlarda false.
ALTER TABLE bank_session ADD COLUMN stroop_skipped BOOLEAN NOT NULL DEFAULT false;

-- 3. Tuş olaylarında fiziksel tuş (KeyboardEvent.code, ör. "Digit7", "Numpad7"). Yalnızca hassas olmayan
--    alanlarda gelir; şifre ve kullanıcı adında, eski olaylarda ve tuş dışı olaylarda NULL. Kod girişinde
--    sayı tuş takımı engellenir; engellenen basışlar kaydedilir ama sunucu onları yok sayar.
ALTER TABLE interaction_event ADD COLUMN key_code VARCHAR(32) NULL;
