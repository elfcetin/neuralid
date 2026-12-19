-- Tanıtım sitesinin istatistik paneli (GET /public/stats) verinin kaynağını göstermek zorunda: simüle
-- edilmiş katılımcılar bu işaretle ayrılır. Gerçek katılımcıların hepsi false (varsayılan); mevcut
-- satırlar ve uygulama kodu değişmez. Sentetik veri üreten araç katılımcıyı true yazar.
ALTER TABLE participant ADD COLUMN synthetic BOOLEAN NOT NULL DEFAULT false;

COMMENT ON COLUMN participant.synthetic IS 'Simüle kullanıcı (sentetik veri); /public/stats dataSource alanını belirler';
