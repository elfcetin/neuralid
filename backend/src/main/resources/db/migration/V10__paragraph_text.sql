-- Paragraf testinin metni değişir (Adım 3b): V9'daki paragraf yerine analysis/paragraph/candidates.py'deki
-- "3: balıkçı" metni (küçük harf, şapkasız; Türkçe Q klavyede uzak geçişler %45, kategori tablosu
-- docs/PLAN.md "Paragraf yazma testi"). Tek kaynak ParagraphFeatureExtractor.TEXT; bu satır istemciye verilen
-- kopyası (testler aynılığı denetler).
--
-- Eski görev satırı silinmez, pasif olur: eski oturumlar hangi metni yazdıklarını korur (task_session.task_id).
-- Yeni oturumlar yeni satırı açar (BankSessionService: aktif PARAGRAPH görevi). Özellik adları değiştiği
-- için eski metnin oturumları yeni profile girmez; eski PARAGRAPH profilleri ilk yeni oturumda kullanılmaz
-- ve yeni metnin 5 oturumundan yeniden kurulur (VerificationService). Hiçbir veri silinmez.

UPDATE task SET active = false WHERE task_id = 'aaaaaaaa-0000-0000-0000-000000000004';

INSERT INTO task (task_id, task_type, difficulty, content, correct_answer, active) VALUES
    ('aaaaaaaa-0000-0000-0000-000000000005', 'PARAGRAPH', 1,
     'sisli bir kış akşamı eski kalede ilk ışık yanar. ahşap iskelede yaşlı bir balıkçı sessizce halat sarar, kedisi sıcak taşa yaslanıp uyuklar. kale kapısında kelebek desenli eski bir kilim asılıdır. şehirden gelen bir gezgin kadim surları keşfetmek isteyince dik yokuşu ağır ağır aşar. gece ilerledikçe sahil derin bir sessizliğe bürünür.',
     'DONE', true);
