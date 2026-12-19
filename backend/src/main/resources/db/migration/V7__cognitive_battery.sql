-- Davranışsal test bataryası: NeuralBank'in DASHBOARD ve TRANSFER segmentleri kalkıyor.
--
-- Oturum = LOGIN + sırayla yapılandırılan testler (neuralbank.battery.tests). Yeni testler kendi
-- migration'larında task satırı ve CHECK değeri olarak eklenecek.
--
-- Hiçbir satır ve sütun silinmez: eski oturumlar (task_session, behavior_vector, risk_assessment,
-- bank_session.transfer_status, step_up_challenge) okunabilir kalır. Yalnızca bu iki segmentte yeni
-- oturum açılmasın diye görevleri pasifleşir.
UPDATE task SET active = false WHERE task_type IN ('DASHBOARD', 'TRANSFER');
