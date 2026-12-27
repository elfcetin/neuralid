# NeuralID planı

## Davranışsal test bataryası (2026-12-19'dan itibaren)

Yön değişti: NeuralBank'in banka **senaryosu ve ekranları** kalktı, arka plandaki doğrulama mantığı **aynen** kaldı. Uygulama bir davranışsal test bataryasına dönüşüyor. NeuralBank hâli `v2-neuralbank` etiketinde; veritabanı yedeği `~/neuralid_neuralbank_yedek.sql` (pg_dump, 2026-12-19). Dal: `feature/cognitive-battery`.

Durum: aşağıdaki "Sıradaki adımlar" tablosu. 7. adım (testlerin düzenlenmesi, V13) uygulandı, commit bekliyor.

### Oturumun yapısı

- **Oturum = LOGIN + sırayla N test.** Sıra `neuralbank.battery.tests` (virgülle TaskType adları; varsayılan `PARAGRAPH,DIGIT_CODE,MOUSE_TARGET,MOUSE_SLIDER,MOUSE_TRACE,STROOP`: oturum = LOGIN → paragraf yazma → kod girişi → hedef tıklama → slider → çizgi takibi → Stroop. Boş bırakılırsa oturum yalnızca LOGIN). Her test bir `TaskType` ve kendi `FeatureExtractor`'ı; segment = `task_session` modeli değişmedi.
- **Yeni test eklemek:** `TaskType` değeri + `FeatureExtractor` @Component + frontend bileşeni (`frontend/src/bank/tests.js`, adı `flow.js`'teki `SEGMENT_LABELS`) + `neuralbank.risk.weights.<TEST>` + task satırı ve CHECK değeri için yeni bir Flyway migration.
- **Risk ağırlıkları** config'den (`neuralbank.risk.weights.<SEGMENT>`): LOGIN ve listedeki her test için tanımlı olmalı, bataryadakiler pozitif, toplamları 1 (±1e-6). `BatteryPlan` açılışta denetler; tutmazsa uygulama başlamaz. Varsayılan `LOGIN=0.20`, `PARAGRAPH=0.25`, `DIGIT_CODE=0.15`, `MOUSE_TARGET=0.10`, `MOUSE_SLIDER=0.10`, `MOUSE_TRACE=0.10`, `STROOP=0.10` (`ConfigDefaultsTest`). `MouseBatteryIntegrationTest` eski dört testlik bataryayı kendi ağırlıklarıyla sabitler. Test eklenince LOGIN'in payı yeniden dağıtılmalı. Bataryada olmayan bir segmentin ağırlığı ancak 0 olabilir: varsayılan ayarlardan gelen anahtar silinemediği için başka bataryalı bir yapılandırma (ör. `BankApiIntegrationTest`) onu 0'lar.
- **Stroop'u atlama (V13):** onay ekranında isteğe bağlı "Renk görme güçlüğüm var, Stroop testini atla". Seçilirse giriş isteği `skipStroop: true` taşır; `BatteryPlan.segments(stroopSkipped)` o oturumun sırasından STROOP'u çıkarır: giriş cevabındaki `tests`'te yok, açılamaz (400), oturum onsuz `COMPLETED` olur, puanlanmaz. Ağırlıklar değişmez: risk motoru skorlanmış segmentlerin ağırlıklı ortalamasını aldığı için Stroop'un payı (0,10) kendiliğinden diğer segmentlere ağırlıklarıyla orantılı dağılır (ör. paragraf 0,25 / 0,90). Seçim `bank_session.stroop_skipped`'e yazılır; admin listesinde "Stroop atlandı" rozeti, detayda "Stroop: Atlandı". Seçim sağlık bilgisine yakın olduğu için yalnızca bu bayrak tutulur, gerekçe sorulmaz.
- **Segment sırası** artık enum sırası değil, açılış sırası (`task_session.started_at`): risk motorundaki "önceki segmentler" ve admin sorguları buna göre. Eski 47 oturumda son karar iki sıralamada da aynı çıktı.
- **Oturumun bitişi:** sıradaki son segment kapanınca oturum `COMPLETED` (varsayılan bataryada MOUSE_TRACE'ten, boş bataryada LOGIN'den sonra). `complete` cevabında `nextSegment` ve `sessionCompleted`. Arayüzdeki "Bitir" ayrıca `POST …/finish` çağırır (tekrarı sorun değil; segment kaldıysa 409 `SESSION_NOT_FINISHED`). Yarım bırakılmış (ABANDONED) segmenti olan oturum tamamlanmış sayılmaz.
- **Profil** oturumun COMPLETED olmasına bağlı değil: hesap sahibinin COLLECTION modundaki PROCESSED segmentlerinden kurulur (`BehaviorVectorRepository.findForParticipant`).
- **Demo sonucu:** son segmentin kararı. ALLOW "Kimlik doğrulandı", STEP_UP "Şüpheli", BLOCK "Reddedildi". Transfer olmadığı için BLOCK da yalnızca sonuçtur, akış kesilmez. COLLECTION'da sonuç gösterilmez.
- **SMS step-up** silinmedi, `neuralbank.step-up.enabled=false` ile kapalı: uç noktalar 409 `STEP_UP_DISABLED`, giriş cevabında `stepUpEnabled=false`, arayüz SMS ekranına gitmez. Açılırsa DEMO'da sırada test varken STEP_UP/BLOCK'ta SMS istenir. SMS geçilince yalnızca STEP_UP `ALLOW`'a döner, BLOCK kalır (eskiden transferden önceki BLOCK da `ALLOW` oluyordu; o kural transfere bağlıydı).
- **Kural:** `PASTE_IBAN` → `PASTE_IN_TEST`: LOGIN dışındaki bir testte herhangi bir alana yapıştırma, +150 (`neuralbank.risk.rules.paste-in-test.points`). `RiskRule.PASTE_IBAN` eski satırlar okunabilsin diye enum'da duruyor, yeni kararda tetiklenmez.
- **Backfill** yalnızca ağırlığı tanımlı (bataryadaki) segmentleri yeniden hesaplar; eski DASHBOARD/TRANSFER kararları olduğu gibi kalır.

### Korunanlar (mantığına dokunulmadı)

LOGIN segmenti (kullanıcı adı + şifre, yalnızca kategori ve zamanlama, BCrypt, en az 10 karakter harf + rakam), olay kaydı, tüm extractor'lar (Dashboard/Transfer extractor'ları ve testleri dahil), ScaledManhattan (MAD tabanı, `UNSCORED_FEATURES`, alan bazlı ortalama), kural motoru, monotonik risk, 500/800 eşikleri, COLLECTION/DEMO modu, profil (5 genuine COLLECTION oturumu), onam (`consentGiven`), `analysis/` klasörü, `/admin` paneli (token, oturum tablosu, alttan açılan detay; yalnızca etiketler uyarlandı).

### Kaldırılanlar

- Backend: `POST /bank-sessions/{id}/transfer`, `GET /bank/instructions` ve DTO'ları; `BankSessionService.submitTransferSegment`/`resolveTransfer`; `SegmentCompletionService.completeTransfer`.
- Frontend: ana sayfa, transfer formu, banka başlığı (ad ve logo), durduruldu ekranı, talimat kartı, sahte hesap verisi (`fakeAccount`), transfer formu yardımcıları, banka CSS'i.

### Eski veri

- **V7** (`V7__cognitive_battery.sql`) yalnızca DASHBOARD ve TRANSFER task satırlarını `active = false` yapar; hiçbir satır ya da sütun silinmez. Eski migration'lar değişmedi.
- `TaskType.DASHBOARD/TRANSFER`, `TransferStatus`, `bank_session.transfer_status`, `step_up_challenge` ve eski `risk_assessment.config` biçimi okunmaya devam eder. Admin panelinde eski segmentler "Ana sayfa (eski)" / "Transfer (eski)", transfer durumu "eski transfer: …" olarak görünür.
- Uç nokta yolları (`/bank-sessions/…`), tablo adları (`bank_session`) ve Java paket adları (`…bank`) şimdilik aynı; yeniden adlandırma ayrı bir adım.
- `analysis/neuralbank_eval.py` segment listesi hâlâ `LOGIN, DASHBOARD, TRANSFER`; yeni testler gelince uyarlanmalı. (Sentetik veri adımında yalnızca `--source` eklendi.)

### Testler

- `BankApiIntegrationTest` genel mekanizmayı `neuralbank.battery.tests=DASHBOARD,TRANSFER` ile sınar: gerçek test olmadığı için extractor'ı hazır eski iki tip test yerine geçer (yalnızca test şemasında yeniden aktif). SMS orada açılarak sınanır.
- `ParagraphBatteryIntegrationTest` (eski adı `BatteryDefaultsIntegrationTest`) bataryayı `PARAGRAPH` ile sınırlayıp (0,4 / 0,6; fare testlerinin ağırlığı 0): batarya LOGIN → PARAGRAPH, SMS kapalı, V10 sonrası görevler (etkin metin "balıkçı"). Paragraf akışı (giriş → paragraf → Bitir → `COMPLETED`) ve admin özeti, paragrafta yapıştırma (`PASTE_IN_TEST`), eski metnin profilinin yenisiyle değiştirilmesi ve 5 profil oturumundan sonra toplam riskin iki segmentin ağırlıklı ortalaması olduğu (0,4 / 0,6) burada sınanır. `MouseBatteryIntegrationTest` varsayılan ayarlarla tam bataryayı sınar (aşağıda "Fare testleri"). `BankApiIntegrationTest`, `PARAGRAPH` ve fare testlerinin ağırlığını 0'layarak eski `DASHBOARD,TRANSFER` bataryasıyla çalışır.
- Bütün testler yerel Docker'daki ayrı `neuralid_test` veritabanında çalışır; geliştirme ve ortak veritabanına bağlanmaz (aşağıda "Ortak veritabanı"). Entegrasyon testleri bu veritabanında kendi şemalarını açıp siler.

### Sıradaki adımlar

| # | Adım | Durum |
|---|---|---|
| 1 | Yapı dönüşümü (bu bölüm) | ✅ 2e45884 |
| 2 | Görsel tasarım: tokenlar (`frontend/src/styles/tokens.css`, açık/koyu tema), karşılama, başlık, onam, giriş/kayıt, test listesi, `TestFrame`, bitiş, admin; geliştirmede `/onizleme` | ✅ 7afa01f |
| 3 | Tanıtım sitesi (`/`), uygulama `/test`'e, herkese açık `GET /public/stats` | ✅ f997fb7 |
| 4 | Sentetik veri üreteci (aşağıda "Sentetik veri") | ✅ uygulandı |
| 5+ | Testlerin eklenmesi (her biri: enum + extractor + bileşen + ağırlık + migration + üreteçte segment fonksiyonu) | |
| 5a | Tasarlanmış paragraf yazma testi (`PARAGRAPH`, aşağıda "Paragraf yazma testi") | ✅ 5ca2fc7 |
| 5b-A | Fare testleri arayüzü (yalnızca `/onizleme`) | ✅ 774bc8a |
| 5b-B1 | Fare testleri backend + bataryaya giriş (aşağıda "Fare testleri") | ✅ 52859de |
| 5b-B2 | Sentetik üreteçte fare segmentleri (aşağıda "Sentetik veri", fare tablosu) | ✅ 776c0e0 |
| 5c | Kod girişi (`DIGIT_CODE`) ve Stroop (`STROOP`): backend, arayüz, üreteç (aşağıda) | ✅ uygulandı |
| 6 | Sonuç ekranı: demo modunda test test tablo (profil durumu, davranış skoru, risk, karar), veri toplamada tamamlanan testler; admin yeni testleri `AdminMetric` ile özetler | ✅ uygulandı |
| 7 | Testlerin düzenlenmesi (V13): oturum ~6–7 dk (kod 4, hedef 10, slider 3, Stroop 24), Stroop'u atlama, Stroop alıştırması gönderilmez, kod girişinde `KeyboardEvent.code` ve numpad engeli, profilin görev sürümüne bağlanması, üreteçte toplu gönderim ve paralellik (aşağıda "Oturum süresi", "Görev sürümü ve profil") | ✅ 9279929 |
| Yayın | Tek servis (Dockerfile, Render), HTTPS, isteğe bağlı CORS (aşağıda "Yayına alma") | ✅ ab2cb27; yayında https://neuralid.onrender.com |
| Yayın-2 | Herkese açık katılım için düzeltmeler: üretilen katılımcı kodu, oturum sayısı/süre bilgisi, telefon/tablet engeli, gizlilikte eksik alanlar + saklama ve silme hakkı, istatistiklerde yalnızca gerçek veri, "sayfa bulunamadı", bağlantı önizlemesi, siteyi uyanık tutan iş akışı, README (aşağıda "Herkese açık katılım") | ✅ uygulandı |

### Paragraf yazma testi (`PARAGRAPH`)

- **Metin (V10, "balıkçı")** `ParagraphFeatureExtractor.TEXT`, 335 karakter, tamamı küçük harf, şapkalı harf yok: "sisli bir kış akşamı eski kalede ilk ışık yanar. …gece ilerledikçe sahil derin bir sessizliğe bürünür." `analysis/paragraph/candidates.py` adaylarından Türkçe Q klavye kategorilerine göre seçildi (`analysis/paragraph/digraphs.py`); son metnin tablosu:

  | Kategori | Çift | | Kategori | Çift |
  |---|---|---|---|---|
  | yakın (≤ 1,5 tuş) | 34 | | aynı el | 113 |
  | orta | 92 | | el değiştirme | 117 |
  | uzak (≥ 5 tuş) | 102 | | aynı parmak | 19 |
  | Türkçe harfli | 57 | | tekrar (ll, ss) | 2 |

  230 kelime içi çift; uzak payı %45 (gündelik metinlerde %32–37), ortalama uzaklık 4,51 tuş. ç 2, ğ 3, ı 17, ş 10, ü 3 kez; **ö yok** (Türkçe kategorisi ö'süz de ≥ 15). Python testi (`analysis/tests/test_paragraph_digraphs.py`) her kategorinin ≥ 15, uzak payının ≥ %40 olduğunu ve metnin backend ile migration'da aynı olduğunu denetler.
- **Metin değişikliği (V10):** PR #42'nin metninin task satırı silinmez, `active = false` olur; yeni metin yeni bir task satırıdır (eski oturumlar hangi metni yazdıklarını korur). Özellik adları değiştiği için eski metinle kurulmuş PARAGRAPH profili kullanılamaz: etkin task'taki ilk oturumda "eski profil" diye bırakılır, kişi yeniden ENROLLING olur, 5 yeni oturumda eskisi silinip yeni profil yazılır (`VerificationService`). Eski task'ın oturumları yeniden işlenirse profile dokunmaz.
- **İstemci** metni segment açılış cevabındaki `content`'ten alır; kopyalanamaz, yapıştırma engellenir (PASTE yine kaydedilir → `PASTE_IN_TEST`), Enter satır açmaz, yazım denetimi kapalı. Hata engellemez; **metnin sonuna gelince** "Devam" açılır. Doğruluk %80'in altındaysa nazik bir uyarı ve **bir kez** "Baştan yaz" hakkı (zorunlu değil). Baştan yazarken `FOCUS paragraph-reset` kaydedilir: hata oranı yazılan metni orada baştan izler, süre özellikleri iki denemeyi de kapsar. "Bu test Türkçe Q klavye gerektirir" notu onay ekranında ve talimatta.
- **Özellikler** (`para_` önekli, 64 adet; algo-v2 ile 73, aşağıda). PR #42'ninkiler korundu: 12 ortak yazma özelliği (dwell/flight, süre, duraksama, düzeltme), metinde ≥ 4 kez geçen 20 karakter için `para_dwell_<c>`, 11 çift için `para_flight_<a>_<b>`, kelime sınırı `LETTER_SPACE` / `SPACE_LETTER`. PR'ın çift listesinden yalnızca `la, ar, le, ka, al` yeni metinde ≥ 4 kez geçiyor; `en, er, ak, da, ım, yo` yerine `ir, bi, es, de, şa, li` alındı. Türkçe Q klavyeye göre (`TurkishQKeyboard`, digraphs.py ile aynı model) eklenenler:
  - `para_digraph{Near,Mid,Far,SameHand,HandSwitch,SameFinger,Turkish}{Mean,Median}Ms`: kelime içi iki harfin basışları arası (down-to-down; tuş bırakılmadan basılan sonraki harf de sayılır), Backspace ve boşluk çifti böler;
  - `para_farNearRatio` (uzak / yakın ortalama), `para_turkishDwellMeanMs` (Türkçe harflerde basılı tutma);
  - `para_errorsPer100`: metnin sonunda kalan yanlış karakter, 100 karakterde (`task.content` ile karşılaştırılır);
  - `para_pausesPer100`, `para_pauseTotalMs`: 500 ms'yi aşan aralıkların 100 basışta sıklığı ve toplamı (aralık başına en çok 10 sn).
  Taban kuralları: `…Ms` 20 ms; `errorsPer100`, `pausesPer100` sayım tabanı 1 (`FeatureVector.COUNT_FEATURES`); oran 1e-3. LOGIN gibi yalnızca alan özellikleri skorlanır. `BOT_TYPING` paragraf alanına da uygulanır.
- **Hizalamaya dayalı hata özellikleri (algo-v2, Parça A; yalnızca ölçülür, skora girmez):** `para_errorsPer100` basılan karakteri yazılan metindeki konumla karşılaştırır; tek bir eksik ya da fazla karakter, silinene kadar sonraki her basışı hatalı gösterir. `TextEntryErrors` her basışı yazılanın hedefin başıyla en iyi hizalanmasına göre (Damerau–Levenshtein/OSA önek uzaklığı) değerlendirir: basış uzaklığı artırıyorsa hatadır; eksik, fazla, yanlış karakter ve yer değiştirmiş iki harf tek hata sayılır. 9 özellik (`ParagraphFeatureExtractor.ERROR_FEATURES`, `ScaledManhattan.MEASUREMENT_ONLY_FEATURES`): `alignedErrorsPer100`, `backspacesPer100`, `correctedErrorsPer100`, `uncorrectedErrorsPer100` (son metinde 100 karakterde), `consecutiveErrorsPer100`, `errorNoticeMs` (hatalı basış → onu silen dizinin ilk silmesi, medyan), `errorFixMs` (o ilk silme → hata silindikten sonraki ilk doğru basış, medyan), `postErrorIntervalMs` (hatadan sonraki 3 basış aralığı, ortalama), `postErrorSlowdown` (bu aralık / tüm basış aralıklarının medyanı). Vektör 73 özellik. Mevcut `para_errorsPer100` değişmedi ve skorlanmaya devam ediyor.
- **Yönlü harf çiftleri (algo-v2, Parça B):** metin değişmedi. Metinde en az 4 kez geçen 17 yönlü çift (`PairTimings.textPairs`; ters yönler ayrı: is/si, al/la, de/ed, il/li; `şa` dahil). Her çift için `para_dd_<a>_<b>` (down-to-down medyanı), `para_ud_<a>_<b>` (up-to-down medyanı; rollover'da negatif), `para_ddn_<a>_<b>` (dd / oturumun bütün harf→harf dd medyanı), `para_ddMad_<a>_<b>` (oturum içi sapma), `para_ddCount_<a>_<b>` (geçerli örnek). Oturumda 3'ten az geçerli örnek varsa süreler eksik. Tuşlar Türkçe küçültmeyle (I → ı) eşlenir, Shift yok sayılır. Vektör 158 özellik.
- **Paragraf skoru: özellik grupları (algo-v2, Parça B).** Düz ortalama yerine grup ağırlıkları (`neuralid.verification.paragraph-groups.*`, application.properties; `ParagraphGroup`, `ParagraphWeights`): harf geçişleri 0,45 (`dd_`, `ud_`, `ddn_`, `digraph…`, `farNearRatio`, kelime sınırı), hata ve düzeltme 0,25 (9 hizalı hata özelliği), basılı tutma 0,10 (`dwell_…`, `dwellMeanMs`, `dwellStdMs`, `turkishDwellMeanMs`), ritim/hız 0,10 (`flightMeanMs`, `flightStdMs`, `totalTypingTimeMs`), duraksama 0,10 (`pauseCount`, `pausesPer100`, `pauseTotalMs`). Grup içinde özellikler eşit pay alır; eksik özellik sayılmaz, boş kalan grubun ağırlığı diğerlerine dağılır. Skora girmeyen ölçümler: `errorsPer100` (zincirleme hata), `correctionCount` (`backspacesPer100` ile aynı), eski 11 `flight_<a>_<b>` (yerine yönlü çiftler), `ddMad_`, `ddCount_`. Kullanıcı içi tutarlılığa göre ağırlık yok (sızıntı riski doğmaz).
- **Sürüm uyumu:** migration yok. Özellik adları değiştiği için eski PARAGRAPH profilleri `VerificationService`'te eskimiş sayılır ve aynı task'ta yeni adlı 5 oturumla yeniden kurulur (V10'daki metin değişikliğiyle aynı yol); eski vektörler yeni profile göre skorlanmaz.
- **Eksik değer:** hata (ya da düzeltilen hata) olmayan oturumda `errorNoticeMs`, `errorFixMs`, `postErrorIntervalMs`, `postErrorSlowdown` 0 değil eksiktir (NaN; `FeatureVector.MAY_BE_MISSING`, başka özellik NaN olamaz). Profilde ortalama ve sapma yalnızca değeri olan oturumlardan çıkar; skorda eksik özellik atlanır ve alanındaki diğer özelliklerin ağırlığı yeniden normalize edilir (`ScaledManhattan.contributions`).
- **Sınırlılık (imleç):** istemci imleç hareketini (ok tuşları, fareyle tıklama) ve seçip silmeyi ayrı kaydetmez. Hata ölçümleri (`errorsPer100` ve hizalamaya dayalı olanlar) yazmayı hep metnin sonunda varsayar: metnin ortasında yapılan bir düzeltme sonda yapılmış gibi izlenir, seçip silme tek silme sayılır. Şimdilik çözülmedi.
- **Admin:** segment adı "Paragraf yazma"; oturum detayında özet: yakın / orta / uzak ortalama geçiş, uzak/yakın oranı, hata oranı (`segments[].summary`).
- **Varsayılan olarak açık**, fare testleriyle birlikte (ağırlıklar yukarıda "Oturumun yapısı"). Yalnızca paragraf için: `neuralbank.battery.tests=PARAGRAPH`, `LOGIN=0.4`, `PARAGRAPH=0.6`, fare testleri `0`.
- **Güvenilir ölçüm ("A", algo-v2 Parça C).** Tek olaydan türeyebilen hata süreleri ancak oturumda en az `ParagraphFeatureExtractor.MIN_ERROR_EVENTS` (3) olay varsa ölçülür, yoksa eksik: `errorNoticeMs`/`errorFixMs` en az 3 düzeltilmiş hatadan, `postErrorIntervalMs`/`postErrorSlowdown` en az 3 hatalı basıştan. Profile bir özellik ancak en az `neuralid.verification.min-profile-values` (3) profil oturumunda değeri varsa girer. Shrinkage ("B": `neuralid.verification.shrinkage-sessions`, kişi-içi MAD'i diğer gerçek kişilerin profil MAD medyanıyla k sözde-oturumla harmanlar) kodda var, varsayılan kapalı (0): gerçek profil sayısı şimdilik yetersiz.
- **Kritik anomali katmanı (algo-v2 Parça C, `CriticalEngine`).** Skorlanan her özellik için robust z = (x − profil medyanı) / max(1,4826 · medyan mutlak sapma, Scaled Manhattan sapma tabanı). Seviyeler `neuralbank.risk.critical.levels.*`: 2–3 hafif, 3–4 orta, 4–6 ciddi, 6+ kritik. Aynı ölçümden türeyen özellikler bir aile (bir harf çiftinin dd/ud/ddn'i, hata oranları, hata süreleri, …) ve oturum boyunca segment+aile başına bir kez sayılır. Kurallar: 3 bağımsız ciddi → HIGH_RISK; 2 bağımsız kritik → BLOCK; 5 bağımsız orta+ → HIGH_RISK; güvenilir harf çiftinde (oturumda ≥ 5 örnek) kritik sapma → HIGH_RISK; harf geçişleri ve hata profilinde aynı anda ciddi → BLOCK. Tek gecikmeye duyarlı özellikler (duraksama, toplam süre, std, en büyük değer, Enter gecikmesi…) en fazla "orta" olur. Fare testleri ayrı: seviyeler 1,5 katı, kendi kuralı (2 bağımsız kritik → HIGH_RISK), tek başına BLOCK yok. Profil < 4 oturum, segmentte < 3 karşılaştırılabilir özellik ya da profil yoksa INSUFFICIENT_DATA. Karar oturum içinde düşmez; finalRisk = max(ağırlıklı risk, önceki risk, taban), taban HIGH_RISK 750, BLOCK 900. **Varsayılan `neuralbank.risk.critical.enforce=false` (gölge mod):** sonuç `risk_assessment.critical`'e (V15) yazılır ve analist panelinde görünür; risk ve karar değişmez. DEMO istemcisine gönderilmez. Girişte kullanıcı adı ve şifrenin yazma hızı (`flight…`, `totalTypingTimeMs`) tek aile (`typing-speed`): aynı kişinin aynı alışkanlığı. Şüpheli oturum profile eklenmez (profil yalnızca ilk K kayıt oturumundan kurulur). V15, Neon'a ancak yayın adımlarıyla uygulanır (aşağıda "algo-v2 yayın adımları"). Canlıda kritik katman uygulanıyor (ekip kararı, 2026-12-24): `NEURALBANK_RISK_CRITICAL_ENFORCE=true` (render.yaml ve Render paneli); gölge moda dönmek için ikisinde de `false`. Yerel varsayılan `false`.
- **Ortak veritabanı koruması (algo-v2, `SharedDatabaseMigrationGuard`).** Backend yalnızca şu üçü birlikteyse açılmaz: veritabanı adresi `neon.tech` içeriyor, Flyway'de uygulanmamış (pending) migration var ve `NEURALID_ALLOW_SHARED_DB_MIGRATION=true` verilmemiş. Migration'lar zaten uygulanmışsa normal açılır. Denetim `Flyway` bean'i oluşturulunca, `migrate`'ten önce yapılır ve yalnızca okur (`flyway_schema_history`); engel varsa hiçbir migration çalışmaz, hata mesajı bekleyen migration'ları sayar. Sebep: bir dalın migration'ı yerelden (`.env` Neon'u gösterirken) yanlışlıkla ortak veritabanına uygulanırsa canlıdaki kod çalışırken şema ve veri değişir; geri almak yedek ister. Eski kod açılmaya devam eder (Flyway kodun bilmediği "gelecek" migration'ları varsayılan olarak yok sayar; denendi: `ab2cb27` V15'teki veritabanıyla açılıyor), ama ör. V14 yeni etkin görevler ekledi ve eski kod görevi dile bakmadan seçer. Render'da `NEURALID_ALLOW_SHARED_DB_MIGRATION=true` (render.yaml): yayında migration'lar bilerek uygulanır. Analiz betikleri: `analysis/algo_v2/` (README).
- **Analiz:** `analysis/neuralbank_eval.py` mevcut bataryanın 7 testini ve birleşik `SESSION` riskini değerlendirir (algo-v2).

### Fare testleri (`MOUSE_TARGET`, `MOUSE_SLIDER`, `MOUSE_TRACE`)

- **Arayüz** (Aşama A, `frontend/src/bank/tests/mouse/`): hedef tıklama (10 daire sırayla), slider (3 hedef değer; bıraktıktan sonra yeniden tutup düzeltilebilir, denemeyi alandaki "Tamam" bitirir), çizgi takibi (basılı tutup eğriyi izleme). Düzen herkes için aynı: `mouse.js` = backend `MouseLayout` (`MouseLayoutTest` denetler). Düzen değişirse yeni task satırı açılır (paragraf metni gibi). **Düzen 2 (V13):** düzen 1'in ilk 10 hedefi (uzaklık 140–380 px, çap 24–72 px, Fitts ID 1,6–4,1 bit korunur) ve ilk 3 slider değeri (79, 39, 60); çizgi takibi değişmedi. Düzen 1'le kaydedilmiş bir oturum yeniden çıkarılırsa yalnızca ilk 10 hedefi sayılır (kayıtlı vektörlere dokunulmaz).
- **Cihaz:** ilk fare testinin talimatında "Fare mi, trackpad mi?" (sekme boyunca hatırlanır). Her fare testinin ilk olayı `MOUSE_DEVICE` (seçim, ekran, pencere, `devicePixelRatio`, alan boyutu); `InputDeviceService` ilk fare segmentinden `bank_session.input_device/screen_width/screen_height/device_pixel_ratio`'ya yazar (V11). Admin detayında "Cihaz".
- **Gönderim:** fare testleri `Logger`'ı kullanmaz; olaylar `recorder.js`'te toplanır, "Devam"da App segmenti kapatmadan önce `/logs/sync` ile 500'lük parçalar hâlinde gönderir (tam sayı ms, kayıt sırasıyla `sequenceNo`; parça başına 3 deneme, olmazsa segment kapanmaz). Konumlar alana göre 0–1, sunucuda alan pikseline çevrilir.
- **Özellikler** (önekler `tgt_`, `sld_`, `trc_`; ortak hareket ölçümleri `MouseTrack`, hız 10 ms'lik yeniden örneklenmiş yoldan):
  - Hedef: hareket süresi, Fitts eğimi/sabiti (ID = log2(D/W+1)), yol verimliliği, tepe hız, hedefi aşma, alt hareket, tıklama öncesi duraksama, basılı tutma, ıskalama.
  - Slider: aşma, geri düzeltme, bırakma sonrası düzeltme, sürükleme hız profili (tepe, ortalama, tepeye varış oranı), son ayara kadar süre, son değerin hedefe uzaklığı.
  - Çizgi: sapma RMS/en büyük (px), hız ve değişkenliği, düzeltme (yoldan çıkıp dönme), köşe/düz hız oranı, süre.
- **Skorlama:** fare segmentlerinde yalnızca testin kendi önekli özellikleri, klavye segmentlerinde fare özellikleri skora girmez (`ScaledManhattan`).
- **BOT_MOUSE** (+400, `neuralbank.risk.rules.bot-mouse.*`): en az 3 hareketin medyanında yol hatası < 1 px **ve** hız CV'si < 0,1. İkisi birden gerekir; bilerek muhafazakâr (`BotMouseRuleTest`, `MouseSignals`).
- **Admin:** segment adları "Hedef tıklama", "Slider", "Çizgi takibi"; her birine özet satırları (`AdminMetric`).
- **Sentetik üreteç** üç fare segmentini de üretir (Aşama B2, aşağıda "Sentetik veri"): kişiye özgü `MouseHabits`, Fitts yasasına uyan çan biçimli hareketler, tarayıcının isabet/slider/çizgi kurallarıyla aynı mantık; BOT_MOUSE'un Python karşılığı (`mouse_signals`) her segmenti denetler.

### Kod girişi testi (`DIGIT_CODE`)

- **Görev:** ekrandaki 6 haneli kodu alana yazıp Enter. **Dört kod (V13)**, herkes için aynı: `909235 018335 486254 126774` (V13 task.content; `DigitCodeFeatureExtractor.CODES` ile aynı, test denetler). Sabit tohumla (20261220) seçildi: her rakam en az 2 kez; rakam satırında yakın (1 tuş) 6, orta (2–3) 5, uzak (≥4) 7, tekrar 2 geçiş. V12'deki altı kodun (`736431 215208 544060 983744 281287 989645`) task satırı pasif; o oturumlar kendi `task.content`'iyle çıkarılır.
- **Arayüz** (`frontend/src/bank/tests/code/`): alan `data-nid-field="code"`, yalnızca rakam, en çok 6, yapıştırma/bırakma kapalı. Yanlış kod: "Kod eşleşmedi", alan temizlenir, aynı kod yeniden; 3 yanlıştan sonra sıradakine geçilir. Sabit metin olduğu için alan hassas değil: tuşlar ham (`Logger`).
- **Sayı tuş takımı kapalı (V13):** `KeyboardEvent.code` `Numpad…` olan her tuş (NumpadEnter dahil) engellenir, "Sayı tuş takımı kapalı: üst sıradaki rakam tuşlarını kullanın" uyarısı çıkar; talimatta "Üst sıradaki rakam tuşlarını kullanın". Rakam satırı uzaklığı özellikleri ancak böyle anlamlı. Engellenen basış kaydedilir ama sunucu yok sayar (`DigitCodeFeatureExtractor.withoutNumpad`): ne yazımın yeniden kurulmasına ne sürelere girer.
- **`KeyboardEvent.code` (V13):** hassas olmayan alanlardaki tuş olayları (`KEYSTROKE`, `KEY_UP`, `DELETION`) fiziksel tuşu `code` alanında taşır → `interaction_event.key_code` (`captureEvents.js`). Şifre ve kullanıcı adında hiç gönderilmez: fiziksel tuş, kategoriye indirgenen değeri ele verirdi. Eski olaylarda `NULL`.
- **Özellikler** (önek `code_`; alan özellikleri `CodeEntryFeatureExtractor` ve `TypingFeatureExtractor` ile): rakam başına basılı tutma (`code_dwell_0..9`), bas→bas geçişler rakam satırı uzaklığına göre (`digraphNearMs/MidMs/FarMs/RepeatMs`), son rakamdan Enter'a (`enterLatencyMs`), kod arası (`interCodeMs`), kod başına süre (`codeTimeMs`), yanlış kod sayısı (`wrongCodeCount`, sayım tabanı). Sunucu girişi `Entry.replay` ile tarayıcının kuralıyla yeniden oynatır. Yalnızca alan önekli özellikler skorlanır (LOGIN ve paragraf gibi); `BOT_TYPING` uygulanır.
- **Admin:** kod başına süre, yakın/uzak geçiş, Enter gecikmesi, yanlış kod.

### Stroop (`STROOP`)

- **Görev:** renk adı (KIRMIZI, YEŞİL, MAVİ, SARI) aynı ya da başka renkte yazılır; yazının **rengine** göre tuş: D kırmızı, F yeşil, J mavi, K sarı (`KeyboardEvent.code`: klavye düzeninden bağımsız). Uyaran temadan bağımsız sabit koyu zeminde.
- **Alıştırma isteğe bağlı.** Segment cevabındaki `seenBefore`, klavyedeki kişinin (`bank_session.actor_id`) bu testi daha önce bitirip bitirmediğini söyler (`TaskSessionRepository.actorHasCompleted`; yarıda bırakılan sayılmaz). İlk seferde alıştırma kendiliğinden başlar. Daha önce bitirdiyse "Başla" doğrudan asıl denemelere geçer, yanında ikincil "Önce alıştırma yap" düğmesi durur (soru sorulmaz). Alıştırma sırasında "Alıştırmayı geç" 5. denemeden sonra açılır (`SKIP_PRACTICE_AFTER`), ara ekrana götürür. Alıştırma kaydedilmediği için özellikler değişmez; yalnızca ısınma kısalabilir.
- **Akış:** 8 alıştırma (doğru/yanlış 600 ms gösterilir), ara ekran, **24 asıl deneme** (V13; önce 40). Deneme: 400 ms "+", uyaran (çizildiği karede kaydedilir), 2500 ms içinde cevap yoksa süre doldu, ardından dizideki bekleme (300–700 ms). Basılı tutulan tuşun tekrarı yok sayılır.
- **Dizi** herkes için aynı (`stroop.js`, tohum 20261220; biçim kelime-renk-bekleme×100 ms):
  - Alıştırma: `RB3 YY3 GR5 RY6 GG3 RR4 BB3 RG4`
  - Asıl (dizi 2, V13): `YY3 GG4 RY4 YG7 RR6 BB6 RR4 BY6 GG7 YB6 GY6 RG6 BB3 YR4 BG4 GB4 RR5 YY7 GR5 RB3 BR6 GG6 YY5 BB6`
  - 12 uyumlu; her renk 6 kez (3'ü uyumlu), her kelime de 6 kez; art arda aynı renk ya da kelime yok; 4 uyumlu/uyumsuz art arda yok.
  - Dizi 1 (V12, 40 deneme) task satırı pasif: `GG3 YB7 RG4 GY5 RR3 BB6 RR3 BG4 YY4 GG4 BB6 YG3 RY4 BR6 YY4 GB3 RR7 GG7 BB7 RY4 GG6 YR7 RB5 GR7 YY5 RR6 BY4 RB6 YY3 GR3 BB6 GG5 YY3 BR4 GY7 RG7 BB3 RR5 BG3 GB3`.
- **Gönderim:** fare testleri gibi kendi kaydı (`RECORDS_OWN_EVENTS`). **Yalnızca asıl denemeler** gönderilir (V13): alıştırmanın uyaranları, cevapları ve tuşları kaydedilmez (sunucu zaten yalnızca `T` aşamasını kullanıyordu). Eski oturumlarda `P:` olayları durur. `STROOP_STIMULUS` "aşama:deneme:kelime:renk", `STROOP_RESPONSE` "aşama:deneme:cevap:doğru(1/0)", `STROOP_TIMEOUT` "aşama:deneme", tuşlar `KEYSTROKE`/`KEY_UP` (değer `KeyboardEvent.code`).
- **Özellikler** (önek `strp_`, yalnızca asıl denemeler; doğru ve ≥150 ms cevaplar): uyumlu/uyumsuz ortalama tepki, Stroop etkisi (`interferenceMs`), medyan, CV, hata sonrası yavaşlama, yorulma (ikinci yarı − ilk yarı), basılı tutma medyanı, 100 cevapta hata, süre dolan, 150 ms'den kısa (önceden basma). Yalnızca kendi önekli özellikleri skorlanır.
- **Sınırlama:** renk körlüğü olan katılımcı için test anlamlı değil: onay ekranındaki seçenekle atlanır (yukarıda "Oturumun yapısı"); analizde `stroop_skipped` oturumlarında STROOP segmenti yoktur. Renk/kelime eşlemesi Türkçe okuma gerektirir.
- **Admin:** uyumlu/uyumsuz tepki, Stroop etkisi, hata oranı %, süre dolan.
- **Sentetik üreteç:** `code_events` (`CodeHabits`: rakam uzaklığı, tekrar kazancı, Enter öncesi kontrol, yanlış rakam/yanlış kod) ve `stroop_events` (`StroopHabits`: log-normal tepki, kişiye özgü Stroop etkisi, hata, hata sonrası yavaşlama, yorulma). Üretilen oturumlar Java çıkarıcılarından geçirilerek denetlendi. Neon'daki mevcut sentetik veri bu iki testten önce üretildi: yeni bataryayla profil için üreteç yeniden çalıştırılmalı (eski SYN'ler `clear.py` ile). V13'ten sonra kısalan testlerin eski profilleri de kullanılmaz (aşağıda "Görev sürümü ve profil"): üreteci V13 merge edildikten sonra yeniden çalıştırmak gerekir.

### Görev sürümü ve profil (V13)

- Kısalan dört testin (kod girişi, hedef tıklama, slider, Stroop) eski task satırları pasif, yeni sürümler yeni satır (`…0011`–`…0014`). LOGIN, paragraf ve çizgi takibi aynı satırda.
- Özellik adları değişmediği halde dağılımları değişir (ör. slider'da aşma sayısı, Stroop'ta yorulma 24 denemede). Bu yüzden profil artık görev **sürümüne** bağlı: `VerificationService` profili, ilk oturumunun task satırı güncel (aktif) task'tan farklıysa eskimiş sayar (V10'daki "özellik adları değişti" kuralının genellemesi). Kişi o testte yeniden ENROLLING olur; yeni sürümün 5 oturumunda eskisi silinip yeni profil yazılır. Profil kurmaya yalnızca aynı task satırının oturumları girer (`BehaviorVectorRepository.findForParticipant(participant, taskId, …)`). Eski sürümün oturumu yeniden işlenirse yeni sürümün profiline göre skorlanmaz.
- Şema değişikliği yok: profilin sürümü kendi oturumlarından okunur.

### Oturum süresi (V13)

Hedef ~6–7 dk. Test süreleri sentetik üreteçten ölçüldü (160 oturum, tohum 42; olay zaman damgalarına göre segmentin ilk ve son olayı arası, ortalama ve %10–%90 aralığı). Talimat ekranı, "Başla"/"Devam" ve test listesi için test başına ~15 sn, onam + giriş için ~60 sn **varsayıldı** (ölçülmedi; gerçek katılımcıyla pilotta ölçülmeli).

| Test | Önce (V12) | Sonra (V13) | Sonra + talimat |
|---|---|---|---|
| Onam + giriş (LOGIN) | 9 sn (6–11) | 9 sn (6–11) | ~1 dk 10 sn |
| Paragraf yazma (değişmedi) | 130 sn (100–154) | 130 sn (100–154) | ~2 dk 25 sn |
| Kod girişi (6 → 4 kod) | 23 sn (18–28) | 16 sn (13–20) | ~30 sn |
| Hedef tıklama (15 → 10) | 17 sn (14–21) | 11 sn (9–14) | ~26 sn |
| Slider (5 → 3) | 20 sn (15–25) | 12 sn (9–16) | ~27 sn |
| Çizgi takibi (değişmedi) | 7 sn (4–9) | 7 sn (5–9) | ~22 sn |
| Stroop (40 → 24; 8 alıştırma dahil) | 83 sn (78–89) | ~58 sn (alıştırma ~20 + asıl 38) | ~1 dk 13 sn |
| Sonuç ekranı | | | ~10 sn |
| **Toplam** | ~4,8 dk test, **~7,5 dk** oturum | ~4,1 dk test, **~6,7 dk** oturum | Stroop'suz ~5,5 dk |

- Oturumun yarısından fazlası paragraf: sentetik kişiler 335 karakteri ~2,6 karakter/sn yazıyor; gerçek, on parmak yazan biri daha hızlı (3–5 karakter/sn → 70–110 sn) olabilir. İlk oturumda kayıt ekranı ~1 dk ekler.
- Olay zaman damgalarından ölçülen sentetik oturum (ilk olaydan son olaya, talimatların bir kısmı dahil): önce ortalama 5,5 dk (4,7–6,7), sonra 4,7 dk (3,9–5,9).

### Sentetik veri

Danışman onayıyla, gerçek katılımcı toplanana kadar sistem **simüle kullanıcılarla** gösterilir. Gerçek veriye geçilince ikisi hiçbir yerde karışmamalı; bu yüzden ayrım veride tutulur, yapılandırmada değil.

**Ayrım nasıl korunur**

- `participant.synthetic` (V8, varsayılan `false`). Oturum sentetiktir: hesap sahibi ya da klavyedeki kişi sentetikse.
- `POST /auth/register` `synthetic: true`'yu yalnızca geçerli `X-Admin-Token` ile kabul eder; yoksa `403 SYNTHETIC_FORBIDDEN` ve hiçbir satır yazılmaz. Normal kayıt değişmedi (alan yok ya da `false`).
- Sunucu gerçek ve sentetik katılımcıyı aynı oturumda kabul etmez (`409 SYNTHETIC_MISMATCH`): sentetik hesaba yalnızca var olan sentetik katılımcı, gerçek hesaba yalnızca gerçek katılımcı girer. Gerçek bir kişinin kodu sentetik olarak yeniden kaydedilemez.
- Herkese açık panel (`/public/stats`) `dataSource` ile kaynağı söyler ve sentetik/karışık veride kapatılamayan uyarı gösterir. Admin listesinde "Sentetik" rozeti ve "Veri: Hepsi/Gerçek/Sentetik" filtresi var. `analysis/export.sh` `synthetic` sütununu yazar; `neuralbank_eval.py --source real` (varsayılan) sentetik satırları dışarıda bırakır.
- Üreteç başlamadan önce sunucunun sentetik kaydı tanıdığını, hiçbir satır yazmayan bir istekle denetler: eski backend alanı yok sayıp hesabı gerçek diye açardı.

**Nasıl üretilir** (`analysis/synthetic/generate.py`, yalnızca Python standart kütüphanesi; `requests` varsa onu kullanır)

- Gerçek API'yi tarayıcının yaptığı gibi kullanır: kayıt → giriş → `/logs/sync` → segment `complete` → `finish`. Veri gerçek katılımcılarınkiyle aynı yoldan geçer: özellik çıkarımı, profil, Scaled Manhattan skoru, kurallar, risk.
- Olaylar tarayıcının giriş sayfasında ürettiğinin aynısıdır (`captureEvents.js`): kullanıcı adı alanına otomatik odak, hassas alanlarda yalnızca tuş kategorisi (`LETTER`, `DIGIT`, `MODIFIER`…), Backspace için `DELETION`, şifre alanına Tab ya da tıklamayla geçiş, Enter ya da düğmeyle gönderme, ≥100 ms aralıklı fare hareketleri (kavisli, minimum-jerk hız profili).
- Her kullanıcı (`SYN01`, `SYN02`…) kendi hesabını açar, 5 profil + 2 doğrulama oturumu yapar. Sonra `--attacks` kadar saldırı: rastgele bir kullanıcı başka bir hesaba şifreyi bilerek kendi ritmiyle girer (actor = saldırgan; başkasının şifresine yabancılık %10–40 yavaşlatır). Tüm oturumlar COLLECTION.
- Şifreler kurala uyar (12 karakter, harf + rakam), `secrets` ile üretilir, yalnızca bellekte tutulur. `--seed` kişilikleri, planı ve tüm zamanlamaları belirler: aynı tohum aynı olay dizilerini verir (şifrenin harf/rakam yapısı ve uzak-tuş geçişleri tohumdan, karakterlerin kendisi `secrets`'tan; olaylar yalnızca kategori taşıdığı için dizi aynıdır).
- Her oturum gönderilmeden önce `BOT_TYPING` (≥8 geçiş, ortalama < 25 ms ya da CV < 0,08) ve `PASSWORD_HESITATION` (≥ 5 sn) kurallarına karşı denetlenir.
- Yeni test eklenince: `SEGMENT_GENERATORS`'a segment adı → üretici fonksiyon. Sunucunun bataryasında üreticisi olmayan test varsa üreteç durur.
- **V13 ile uyum:** 4 kod (segment açılış cevabından), 10 hedef, 3 slider, 24 Stroop denemesi; Stroop alıştırması tarayıcıdaki gibi gönderilmez (süresi yine geçer); sentetik kişiler Stroop'u atlamaz (`skipStroop: false`); kod alanındaki tuşlar `code` taşır (hep üst sıra: `Digit…`, numpad yok). Paragrafta `code` üretilmez (sunucu kullanmıyor).
- **Hız (V13):** (1) bir segmentin olayları tek `/logs/sync` isteğinde gider (sunucu sınırı 500 → 5000; tarayıcı yine 500'lük parçalar). Oturum başına istek ~29 → 22 (ölçülen olay sayılarından). (2) `--workers N` (varsayılan 4): farklı kullanıcıların oturumları paralel; bir kullanıcının 7 oturumu kendi içinde sırayla; saldırılar bütün kullanıcı oturumlarından sonra, paralel. Oturumların rastgele dizileri çalıştırmadan önce plan sırasıyla çekilir: aynı tohum, paralellikten bağımsız aynı olaylar (yerelde `--workers 1` ve `4` aynı doğrulama sonuçlarını verdi).
- **Ölçüm (yerel Docker, 20 kullanıcı + 20 saldırı = 160 oturum, tohum 42):** V12 üreteci 84 sn; V13 `--workers 1` 73 sn; `--workers 4` **31 sn**. Neon'da ölçülmedi (ortak veritabanında çalıştırılmadı). Neon'daki ~36 dk neredeyse tamamen istek başına veritabanı gidiş-dönüşü olduğu için kazanç asıl paralellikten beklenir: kabaca istek sayısı ×0,76 ve 4 paralel → ~6–9 dk tahmini; Neon'un bağlantı sınırı ve backend'in havuzu (Hikari 10) nedeniyle `--workers` 8'i geçmemeli.

**Kişisel parametreler** (kullanıcı başına sabit, oturumdan oturuma ±%6 sapma)

| Parametre | Aralık | Not |
|---|---|---|
| Tuş basılı kalma ortalaması | 80–130 ms | sapma ortalamanın %15–30'u; log-normal |
| Tuşlar arası geçiş (KEY_UP → sonraki basış) | 110–280 ms | sapma %30–55 (CV); log-normal |
| Uzak tuş geçişi ek gecikmesi | 25–90 ms | Q klavyede ≥ 3 tuş uzaklık |
| Harf ↔ rakam satırı ek gecikmesi | 30–120 ms | |
| Duraksama olasılığı | tuş başına %1–5 | 0,4–1,6 sn (2 sn'lik PAUSE eşiğinin altında) |
| Düzeltme olasılığı | tuş başına %0–4 | yanlış tuş, ~260 ms fark etme, Backspace |
| Büyük harf | Shift / CapsLock / küçük yazar | 5 : 2 : 3 |
| Şifreye geçiş, gönderme | Tab %20–90, Enter %30–90 | yoksa fareyle |
| Fare hızı | 1,6–3,6 ms/px | |

**Paragraf alışkanlıkları** (`ParagraphHabits`, kullanıcı başına; ayrı rastgele diziden çekilir, LOGIN olayları değişmez). Tuş konumları `analysis/paragraph/digraphs.py`'den (backend `TurkishQKeyboard` ile aynı): ı ve i ayrı tuşlar, virgül orta satırın sonunda.

| Parametre | Aralık | Not |
|---|---|---|
| Uzaklık etkisi | 4–14 ms / tuş | geçiş += bu × mesafe; kişiye özgü eğim (Fitts benzeri) |
| El değiştirme kazancı | 10–40 ms | iki el dönüşümlü daha hızlı |
| Aynı parmak cezası | 20–60 ms | aynı parmakla iki farklı tuş en yavaş |
| Türkçe harf yavaşlığı | 10–60 ms geçiş, basılı tutma +%0–15 | ç ğ ı ö ş ü |
| Yanlış tuş | karakter başına %1–6 | komşu tuş (≤ 1,5) |
| Düzeltme payı | yanlışların %60–98'i | gerisi metinde kalır; fark etme 200–450 ms |

**Literatürle karşılaştırma** (aralıklar elle seçildi; literatür yalnızca makul bölgeyi gösterir)

- Dhakal ve ark. (CHI 2018, 168 bin kişi, 136 milyon tuş): tuşlar arası aralık ortalaması ≈ 239 ms; düzeltilmeyen hata ≈ %1,2; karakter başına tuş ≈ 1,17. Üreteç: basış arası ≈ 190–410 ms (basılı tutma + geçiş); düzeltilmeyen hata %0,02–2,4; karakter başına tuş ≈ 1,01–1,12 (yalnızca yanlış tuş + Backspace; başka düzenleme yok).
- Salthouse (1986, Psychological Bulletin): iki el dönüşümlü çiftler aynı el çiftlerinden hızlı, aynı parmakla yazılan çiftler en yavaş; tuşlar arası süre metnin anlamından çok harf çiftinin motor özelliklerine bağlı.
- Uzaklık etkisi (Fitts yasası): hedef uzaklaştıkça hareket süresi artar; on parmak yazanlarda etki küçük, iki parmakla bakarak yazanlarda büyüktür (Feit ve ark., CHI 2016). Kişiye özgü eğim bu farkı temsil eder.
- Türkçe harfler (ç ğ ı ö ş ü) klavyenin sağ kenarında; Türkçe Q'ya alışık olmayan ya da İngilizce düzenden gelen kişide yavaşlama beklenir. Büyüklüğü için Türkçe'ye özgü bir ölçüm bulunmadı; aralık varsayımdır.

> **Uyarı:** sentetik sonuçlar üretecin varsayımlarını yansıtır, gerçek insan sonucu değildir. Uzak/yakın farkı, Türkçe harf yavaşlığı ve hata oranı üretece biz koyduğumuz için ölçülür; bunların gerçek kişileri ayırıp ayırmadığını yalnızca gerçek veri gösterir.

**Fare testleri** (`MouseHabits`, `target_events` / `slider_events` / `trace_events`; ayrı rastgele dizi `tohum:mouse:i`, LOGIN ve paragraf olayları değişmez)

| Parametre | Aralık | Not |
|---|---|---|
| Cihaz | fare %60, trackpad %40 | `MOUSE_DEVICE` seçimi; trackpad daha yavaş (Fitts a/b yüksek), 60 Hz |
| Örnek sıklığı | fare 60 / 125 / 250 Hz | pointermove aralığı ±%20 |
| Fitts sabiti / eğimi | fare 80–220 ms + 90–190 ms/bit; trackpad 150–320 + 140–240 | süre = a + b·log2(D/W + 1), ±%8 |
| Hız profili | minimum-jerk, tepe hareketin %35–50'sinde | çan biçimli; BOT_MOUSE'un hız CV ölçümü ≈ 0,6–1,0 |
| Yay | mesafenin %2–9'u, kişiye göre yön | yol hatası > 1 px |
| Varış saçılması | hedef yarıçapının %15–45'i | dışarı düşerse TARGET_MISS, ikinci deneme daha dar |
| Hedefi aşma | hareket başına %5–35 | aşıp geri dönme: iki alt hareket |
| Titreme | 0,2–0,9 px | el dururken olay yok (tarayıcı gibi), ara sıra tek küçük kayma |
| Tıklama öncesi bekleme / basılı tutma | 60–220 ms / 70–150 ms | |
| Slider | bırakma saçılması 1,5–6 px (6 px = 1 değer); kabul edilen fark 0–2 | fark büyükse yeniden tutup düzeltir; uzun sürüklemede %5–35 aşma |
| Çizgi | hız 0,25–0,6 px/ms (trackpad 0,2–0,32), salınım 2–11 px, dönemeçte %15–60 yavaşlama | %0–35 bir kez yoldan çıkıp döner (uyarı), %0–25 erken bırakıp kaldığı yerden sürdürür |

Üretilen olaylar backend'in kendi extractor'larından ve `MouseSignals`'tan geçirilerek denendi (40 kişi × 3 test, V12 düzeniyle: 15 hedef, 5 slider): BOT_MOUSE hiç tetiklenmedi, özelliklerde boş ya da sonsuz değer yok; Fitts eğimi medyanı ≈ 180 ms/bit, tıklama öncesi duraksama medyanı ≈ 140 ms, slider tepe hıza varış oranı ≈ 0,31, çizgide dönemeç/düz hız oranı ≈ 0,87. Gürültülü kişilerde (ıskalayan, aşan) 15 hedefle Fitts eğimi az da olsa negatif çıkabilir (40'ta 1).

- Literatür: Fitts (1954), MacKenzie (1992) fare için a ≈ 0–400 ms, b ≈ 100–250 ms/bit; Flash ve Hogan (1985) minimum-jerk yörünge; hızlı hamlelerde hız tepesi hareketin ilk yarısındadır. Aralıklar bu bölgede elle seçildi.
- Testler (`test_synthetic_tools.py`): düzen `mouse.js` ile aynı; isabet/ıskalama, slider değeri ve çizgide ilerleme olaylardan tarayıcı kuralıyla yeniden hesaplanınca tutuyor; sabit hızlı düz hareket BOT_MOUSE sayılıyor.

**Temizlik**: `analysis/synthetic/clear.py` yalnızca sentetik katılımcılara bağlı satırları (oturum, segment, olay, vektör, doğrulama, risk, SMS, profil, hesap, katılımcı) siler. Önce tablo başına sayıyı gösterir, `evet` bekler. Silme tek işlemdir; sayılar onaylananla aynı değilse ya da gerçek veri sayıları değişecekse geri alınır. Karışık oturum varsa hiçbir şey silmez.

**Sınırlılıklar: gerçek insan verisinin yerine geçmez**

- Parametreler elle seçilmiş aralıklardan bağımsız çekilir; gerçek insanlarda özellikler birbiriyle ilişkilidir (hızlı yazan genelde daha düzenlidir), yorgunluk, öğrenme (aynı şifreyi yazdıkça hızlanma), cihaz ve klavye farkı, dikkat dağınıklığı yoktur.
- Kişiler arası fark yalnızca bu birkaç parametreden gelir. Saldırganın ritmi kendi kişiliğinden ve sabit bir "yabancılık" çarpanından ibarettir; gerçek bir saldırgan taklit etmeye çalışabilir.
- Fare hareketi yalnızca giriş formundaki birkaç noktaya gider; fare özellikleri şimdilik skora girmez.
- Bu yüzden sentetik verideki EER, ayırt etme oranı ve eşikler hiçbir şey kanıtlamaz; **eşik kalibrasyonu gerçek veriyle yapılmalı**. Örnek: 8 kullanıcı ve 10 saldırıyla yapılan denemede gerçek kullanıcıların LOGIN skoru ortalaması 0,57 (0,33–1,19), saldırganlarınki 1,48 (0,58–2,52) çıktı: sıralama doğru, ama 3,0 eşiğini hiçbir saldırgan geçmedi. Bu üretecin parametrelerinin bir sonucudur; eşik bu veriye göre değiştirilmemeli.

### Ortak veritabanı

Ekip tek bir bulut PostgreSQL (Neon) kullanır: toplanan gerçek veri herkes için aynı yerde. Yerel Docker kişisel geliştirme ve testler için kalır.

**Bağlanmak.** Ayarlar depo kökündeki `.env`'de (git'e girmez; şablon `.env.example`). Backend `DB_URL` tanımlıysa oraya bağlanır, değilse yerel Docker'a:

```
DB_URL=jdbc:postgresql://<host>/<veritabani>?sslmode=require
DB_USER=<neon-kullanici>
DB_PASSWORD=<neon-sifre>
NEURALBANK_ADMIN_TOKEN=<uzun rastgele değer>
LOCAL_DB_NAME=neuralid
LOCAL_DB_USER=neuralid
LOCAL_DB_PASSWORD=<yerel Docker şifresi>
```

- Host ve veritabanı adı Neon panelindeki bağlantı bilgisinden (ör. `ep-…-123456.eu-central-1.aws.neon.tech`, `neondb`). Kullanıcı ve şifre adrese değil `DB_USER` / `DB_PASSWORD`'a yazılır. Öneri: `-pooler` içermeyen (doğrudan) adres; Flyway migration sırasında oturum düzeyinde kilit kullanır, işlem düzeyinde havuzlama (PgBouncer) bununla sorun çıkarabilir.
- `LOCAL_DB_*` yerel Docker'ındır (docker compose ve testler). `DB_USER` / `DB_PASSWORD` artık yalnızca ortak veritabanınındır; `DB_URL`'siz eski `.env`'ler (`DB_NAME` / `DB_USER` / `DB_PASSWORD` yerel Docker'ı gösterir) değişmeden çalışır.
- `NEURALBANK_ADMIN_TOKEN`: admin paneli ve sentetik kayıt bu token'ı ister. Ortak veritabanında herkesin bildiği varsayılan (`neuralbank-demo-admin`) kalırsa backend açılışta uyarı yazar. Uzun rastgele bir değer üretin (ör. `openssl rand -hex 24`), ekip içinde güvenli bir kanaldan paylaşın.
- Backend açılışta hangi veritabanına bağlandığını yazar (adres; kullanıcı ve şifre değil): `Veritabanı: ORTAK (host:5432/db)` ya da `Veritabanı: yerel (…)`.

**V13 ortak veritabanına yalnızca merge'den sonra.** `feature/cognitive-battery` dalındaki backend `.env`'deki `DB_URL` ile (Neon) başlatılırsa V13 ortak veritabanına uygulanır. Dal merge edilene kadar backend'i yerel Docker'la çalıştırın (aşağıda "Yerel Docker'a dönmek").

**Kural: backend'i başlatmadan önce her zaman `git pull`.** Flyway migration'ları backend açılırken uygulanır, ortak veritabanında herkes için:

- Eski kodla açılan backend, veritabanında kendinden yeni bir migration görünce varsayılan olarak onu yok sayar ve yeni şemayla uyarısız çalışır; yanlış ya da eksik veri yazabilir.
- Henüz merge edilmemiş bir dalın migration'ı ortak veritabanına uygulanırsa herkesi etkiler ve aynı numaralı başka bir migration (ör. iki dalda farklı V9) gelince checksum hatası yüzünden kimsenin backend'i açılmaz. Yeni migration'ı önce yerel Docker'da deneyin; ortak veritabanına yalnızca ortak daldan (`git pull` sonrası) bağlanın.
- Uygulanmış bir migration dosyası değiştirilmez; düzeltme yeni bir migration'dır.

**Testler neden her zaman yerelde.** Entegrasyon testleri şemaları Flyway `clean` ile siler, test verisi yazar ve `DROP SCHEMA` çalıştırır; ortak veritabanında bu gerçek veriyi yok eder. Bu yüzden:

- `src/test/resources/config/application.properties` testlerin bağlantısını yerel `neuralid_test` veritabanına sabitler (`TEST_DB_NAME` ile değişir; yoksa ilk testte oluşturulur). `DB_URL` testlerde hiç okunmaz; kullanıcı `LOCAL_DB_USER` / `LOCAL_DB_PASSWORD`.
- `TestDatabaseGuard` her Spring test bağlamından önce adresi denetler: adres `neon.tech` içeriyorsa, yerel değilse ya da test veritabanı değilse testler "TESTLER DURDURULDU" hatasıyla durur (ör. biri `SPRING_DATASOURCE_URL`'i ortak veritabanına çevirirse). Denendi: `DB_URL` Neon'u gösterirken testler yerelde geçer; datasource adresi Neon'a çevrilince durur.

**Sentetik veri ortak veritabanında.** `generate.py` veriyi backend API'si üzerinden yazar: backend hangi veritabanına bağlıysa veri oraya gider ve herkes görür (admin'de "Sentetik" etiketi, panelde ayrı). Token `NEURALBANK_ADMIN_TOKEN`'dan (ortam ya da `.env`). `clear.py`, `DB_URL` tanımlıysa ortak veritabanını hedefler: başta "ORTAK veritabanı" uyarısı, silmeden önce "evet"ten ayrı olarak büyük harflerle "ORTAK" yazılması istenir; `--local` yerel Docker'ı seçer. psql yerel `neuralid-db` container'ında çalışır; ortak veritabanının kullanıcı ve şifresi komut satırına değil ortam değişkeniyle geçer. `export.sh` ve `rescore_p10.py` şimdilik yalnızca yerel container'ı okur.

**Yerel Docker'a dönmek.** `.env`'de `DB_URL`, `DB_USER`, `DB_PASSWORD` satırlarının üçünü de `#` ile kapatın ve backend'i yeniden başlatın; açılışta `Veritabanı: yerel (localhost:5432/neuralid)` görünmeli. Yalnızca `DB_URL`'i kapatırsanız backend yerel Docker'a Neon kullanıcısıyla bağlanmaya çalışır ve açılmaz. Yerel container: `docker compose up -d` (`LOCAL_DB_*` ile).

### Yayına alma (katılımcıların erişeceği sunucu)

**Yapı: tek servis.** Kökteki `Dockerfile` frontend'i (Vite) derleyip backend jar'ının içine (`classpath:/static`) koyar; Spring Boot hem `/api/**`'yi hem sayfaları aynı adresten sunar. Frontend'in kendi yolları (`/test`, `/admin`) `SpaForwardController` ile `index.html`'e yönlenir; yenileme ve doğrudan bağlantı çalışır. Aynı origin olduğu için CORS gerekmez; HTTPS'i barındırma platformu verir (`server.forward-headers-strategy=framework`: gerçek adres ve şema vekilin başlıklarından). Veritabanı Neon'dur (ortak veritabanı); platformda ayrı veritabanı yok.

**Platform: Render (ücretsiz web servisi), `render.yaml`.** Frankfurt bölgesi (Neon da orada). Ücretsiz planın sınırları: 512 MB bellek (JVM'e %75), 15 dakika istek gelmezse servis uyur ve ilk istek ~1 dakika bekler. Pilot ve veri toplama günlerinde katılımcıya bağlantı göndermeden birkaç dakika önce adres bir kez açılmalı. Alternatifler: Railway (deneme kredisi), Fly.io (kart ister), okul sunucusu (aynı imaj: `docker run -p 8080:8080 --env-file .env neuralid`).

**Kurulum (bir kez, repo sahibi ya da yetkili):**
1. https://render.com → GitHub ile giriş → New → Blueprint → `elfcetin/neuralid` reposu (özel repo için Render'ın GitHub uygulamasına bu repoya erişim verilir). Render `render.yaml`'ı okur, `neuralid` servisini önerir.
2. Ortam değişkenleri: `DB_URL` (`jdbc:postgresql://<neon-host>/neondb?sslmode=require`, `-pooler`'sız adres), `DB_USER`, `DB_PASSWORD` (Neon). `NEURALBANK_ADMIN_TOKEN`'ı Render rastgele üretir: Environment sekmesinden okunur, ekiple güvenli kanaldan paylaşılır (`generate.py` ve admin paneli bunu ister). `NEURALID_STRICT_STARTUP=true`: varsayılan token ile ortak veritabanına açılmaz.
3. Apply → ilk derleme 5–10 dakika. Adres `https://neuralid-xxxx.onrender.com`; sağlık: `/api/health` (veritabanına dokunmaz), katılımcı bağlantısı `/test`, demo `/test?demo=1`, panel `/admin`.
4. `render.yaml`'daki `branch` yayınlanan daldır (şimdilik `feature/cognitive-battery`); her push otomatik yayınlanır. Dal `main`'e alınınca `branch: main` yapılmalı.

**Dikkat:**
- Yayındaki backend açılırken Flyway migration'ları **ortak veritabanına** uygular (yukarıdaki kural): yayınlanan dala yalnızca yerelde denenmiş migration girmeli.
- Neon bağlantı havuzu boşta bağlantı tutmaz (`hikari.minimum-idle=0`): servis uyanıkken bile Neon kullanılmayınca uykuya geçer, ücretsiz işlem saati korunur.
- Frontend ayrı bir yerde barındırılırsa (ör. statik site): derlemede `VITE_API_BASE=https://<backend-adresi>`, backend'de `CORS_ALLOWED_ORIGINS=https://<frontend-adresi>` (virgülle birden çok). Varsayılan ikisi de boş: aynı origin, CORS kapalı.
- Yerelde imajı denemek: `docker build -t neuralid .` sonra `docker run --rm -p 8080:8080 --env-file .env neuralid` → http://localhost:8080 (`.env` imaja girmez, `.dockerignore`).

**Şu anki kurulum (21 Ara 2026).** Render servisi `neuralid`, Onur'un fork'u `mooringaa/neuralid`, dal `feature/cognitive-battery` (Render GitHub uygulaması `elfcetin` hesabına kurulamadığı için). Ana depoya merge edilen her şey fork'a kopyalanınca yayınlanır:

```
git fetch origin
git push -f fork origin/feature/cognitive-battery:feature/cognitive-battery
```

Elif kendi hesabına Render uygulamasını kurarsa (github.com/apps/render/installations/new) servis ana depoya bağlanır ve bu adım kalkar. Admin token Render → neuralid → Environment → `NEURALBANK_ADMIN_TOKEN`.

### algo-v2 yayın adımları

`feature/algo-v2`'yi canlıya almak (Parça B paragraf özellikleri, Parça C kritik katman gölge modda, V15). Sıra önemli: **yedek → merge → deploy → yeniden işleme → kontrol**. Katılımcının oturum yapmadığı bir saatte; yeniden işleme sırasında profiller ve kararlar silinip yeniden kurulur.

**0. Hazırlık.** Yerelde bütün testler geçiyor (`./mvnw test`, `npm test`, `npm run lint`, `pytest`). Neon'un migration durumu salt okunur bakılır: son sürüm V14 (`english content`) olmalı, V15 olmamalı.

**1. Yedek.** İkisi birden:
- Neon panelinde Backup & Restore → elle snapshot (ad: `manual-<tarih>-before-algo-v2`). Ücretsiz planda geri alma penceresi 6 saat; snapshot onun dışında kalır.
- `pg_dump` dosyası (yukarıda "Yedek"; ör. `~/neuralid-yedek-<tarih>-before-algo-v2.dump`). Dosya repoya girmez; ekibin ortak sürücüsüne.

**2. Merge.** `feature/algo-v2` → `feature/cognitive-battery` (yayınlanan dal), GitHub'da pull request ile, ekip onayıyla. Dikkat: algo-v2 `origin/main`'i içerir (PR #47–49: İngilizce sürüm, site hazırlığı); merge bunları da canlıya götürür. `main`'e de aynı PR ya da ayrı merge. `render.yaml`'daki iki yeni değişken merge ile gelir:
- `NEURALID_ALLOW_SHARED_DB_MIGRATION=true`: V15'in yayında uygulanması için.
- `NEURALBANK_RISK_CRITICAL_ENFORCE=true`: kritik katman canlıda uygulanır (ekip kararı, 2026-12-24). Render panelindeki değerle aynı tutulmalı; yoksa Blueprint senkronizasyonu paneldeki değeri render.yaml'dakine çevirir.

Render Blueprint değişkenleri otomatik eşitlemiyorsa ikisi Render → neuralid → Environment'ta elle eklenir. **Deploy'dan önce** kontrol edin: `NEURALID_ALLOW_SHARED_DB_MIGRATION` yoksa yeni sürüm V15 beklediği için açılmaz (koruma), sağlık denetimini geçemez; Render eski sürümü çalıştırmaya devam eder.

**3. Deploy.** Şu anki kurulumda fork'a kopyalama ("Şu anki kurulum" yukarıda): `git fetch origin && git push -f fork origin/feature/cognitive-battery:feature/cognitive-battery`. Render derler (5–10 dk) ve açılışta V15'i Neon'a uygular. Render loglarında beklenenler: `Ortak veritabanına 1 migration uygulanacak (NEURALID_ALLOW_SHARED_DB_MIGRATION=true): V15__critical_assessment`, `Successfully applied 1 migration`, `Veritabanı: ORTAK`. Sonra `/api/health` 200 ve `/admin` açılıyor.

**4. Yeniden işleme.** Var olan oturumların vektörleri, profilleri, doğrulamaları ve risk kararları yeni algoritmayla baştan hesaplanır (ham olaylara, oturumlara ve görevlere dokunmaz). Depo kökündeki `.env` Neon'u gösterirken, deploy edilen commit'ten derlenmiş jar'la, `backend/` içinden:

```
cd backend && ./mvnw -q clean package -DskipTests
# 4a. Kuru çalıştırma: salt okunur sayar, hiçbir şey yazmaz; "Uygulanmamış migration: yok" olmalı
java -jar target/backend-0.0.1-SNAPSHOT.jar reprocess --neuralid.reprocess.dry-run=true \
  --neuralid.reprocess.allow-shared-database=true --neuralid.reprocess.confirm-database=neondb
# 4b. Gerçek çalıştırma (sayılar beklenenle uyuşuyorsa)
java -jar target/backend-0.0.1-SNAPSHOT.jar reprocess \
  --neuralid.reprocess.allow-shared-database=true --neuralid.reprocess.confirm-database=neondb
```

Kurallar (`ReprocessService`): veritabanı adı her zaman yazılarak onaylanır; Neon ya da yerel olmayan bir adreste ayrıca `allow-shared-database=true` gerekir. Bu bayrakla ve kuru çalıştırmada komut **migration uygulamaz** (Flyway kapalı açılır); bekleyen migration varsa gerçek çalıştırma hiçbir şeyi silmeden durur. Silme tek işlemde; yeniden hesaplama segment segment, gönderilme sırasıyla. Yerel provada (Neon kopyası, 963 segment) 16 saniye sürdü, 0 hata; Neon'a ağ üzerinden daha uzun sürer (ölçülmedi). Çıkış kodu 0 değilse (çıkarma hatası) log'daki segment kimliklerine bakılır.

**5. Kontrol.**
- Kuru çalıştırmayı tekrar: segment sayısı aynı, `risk_assessment` sayısı yeniden işlenen segment sayısına eşit.
- Salt okunur sorgu: `select count(*) filter (where critical is not null), count(*) from risk_assessment;` (yeniden işlenen her kararda `critical` dolu), oturum başına son risk dağılımı ve `action` sayıları (ALLOW / STEP_UP / BLOCK) eskisiyle karşılaştırılır.
- `/admin`'de birkaç oturum: "Kritik anomali (gölge mod)" paneli dolu, "nedenler" kendi segmentinde.
- Bir gerçek oturum (collection ve demo) baştan sona; açılışta hata yok.
- Sorun varsa geri dönüş: Render'da önceki deploy'a dönülür (eski kod V15 ile açılır) ve veri gerekiyorsa adım 1'deki snapshot'tan geri yüklenir.

**Sonra.** Kritik katman ilk günden uygulanıyor; ilk günlerde admin panelinde BLOCK / HIGH_RISK kararları ve gerçek kullanıcılarda yanlış engelleme izlenir. Gerekirse Render'da (ve render.yaml'da) `NEURALBANK_RISK_CRITICAL_ENFORCE=false` ile gölge moda dönülür; yeniden deploy yeterli, veri değişmez.

### Herkese açık katılım

- **Katılımcı kodu.** İlk kez katılana onam ekranında `NID-` + 5 karakterlik kod üretilir (karışan 0/O, 1/I/L yok; 31^5 olasılık) ve "Kodumu not aldım" onayı istenir; kişi kendi kodunu seçmez, kodlar çakışmaz. Daha önce katılan ya da araştırmacıdan kod alan kodunu yazar. Kabul edilen kod tarayıcının `localStorage`'ında (`neuralid-participant-code`) hatırlanır ve sonraki oturumda hazır gelir. Aynı kodla ikinci hesap zaten açılmaz (`USERNAME_TAKEN`). Elle verilen eski kodlar (P07 gibi) çalışmaya devam eder.
- **Oturum sayısı ve süre** (`frontend/src/study.js`, backend'deki `neuralid.verification.enroll-sessions` ile aynı tutulmalı): tanıtım sitesi, karşılama, onam ve bitiş ekranı "en az 5 oturum, her biri ~7 dakika" der; bitiş ekranı kodu ve sonraki oturumu hatırlatır.
- **Telefon/tablet.** Hassas işaretçi yoksa (`(any-pointer: fine)`) ya da pencere 640 pikselden darsa karşılama ekranında test başlatılmaz; bağlantıyı kopyalama düğmesi var (`bank/device.js`).
- **Gizlilik.** Toplananlar listesine ekran boyutu ve fare/trackpad seçimi, paragraf ve kod testlerinde basılan tuşlar eklendi. Saklama (ekip kararı): proje süresince; proje bitince katılımcı kodları rastgele numaralarla değiştirilir, veri anonim tutulur. Erişim yalnızca ekip; sunucular Frankfurt. Silme: katılımcı kodunuzla ekipten birine. Herkese açık toplama için **etik kurul onayı gerekip gerekmediği danışmana sorulmalı**; onay alınırsa numarası onam metnine eklenmeli.
- **İstatistikler.** Yayında `PUBLIC_STATS_REAL_ONLY=true`: tanıtım sitesi sentetik oturumları saymaz; 5 gerçek kişiden az grup yine gizlidir. Yerelde kapalı (sentetik veriyle demo).
- **Bilinmeyen adres.** Sayfa adresiyse (API değil, son parçada nokta yok) sunucu `index.html`'i 404 ile verir, frontend "Sayfa bulunamadı" gösterir (`SpaFallback`, `routes.js` NOT_FOUND). API ve eksik dosyalar JSON 404 alır.
- **Bağlantı önizlemesi.** `index.html`'de açıklama ve Open Graph etiketleri; görsel `frontend/public/og.png` (1200×630). Adres değişirse `og:url` ve `og:image` güncellenmeli.
- **Uyanık tutma.** `.github/workflows/keepalive.yml` TR 08–00 arası 10 dakikada bir `/api/health`'i çağırır (veritabanına dokunmaz). Zamanlanmış iş akışları yalnızca **varsayılan dalda** çalışır: deponun varsayılan dalı `feature/cognitive-battery` yapılmalı (ya da bu dosya `main`'e alınmalı).

### İngilizce sürüm (V14)

- **Arayüz dili.** Tanıtım sitesi ve katılımcı arayüzü Türkçe ve İngilizce; admin paneli Türkçe kalır. Sıra: `?lang=en|tr` bağlantısı > kişinin seçimi (`localStorage` `neuralid-lang`) > tarayıcı dili (Türkçe ise tr, değilse en). Üst çubukta TR/EN düğmesi (katılımcı arayüzünde yalnızca giriş yapılmamışken). Kod: `frontend/src/i18n/` (`useLang`, `useText`), bileşenlerde `TEXT = { tr, en }`.
- **İçerik dili hesaba bağlı.** Kayıt anındaki arayüz dili `bank_account.language`'e yazılır (TR/EN) ve değişmez. Paragraf ve Stroop görevleri dile göre seçilir (`task.language`; dile bağlı olmayan testlerde boş). Böylece bir kişinin profili hep aynı dildeki görevlerden oluşur; arayüz dili sonradan değişse de testler değişmez. Segment cevabında `language` alanı istemciye içerik dilini söyler.
- **İngilizce paragraf** (`ParagraphFeatureExtractor.TEXT_EN`, 380 karakter). Klavye modeli fiziksel tuş konumuna göre (`PhysicalKeyboard`, `KeyboardEvent.code`): Q, Dvorak ya da Türkçe Q fark etmez. 233 harf çifti; yakın 30, orta 126, uzak 67 (%29; sıradan İngilizcede %19), aynı el 105, el değişimi 128, aynı parmak 16. Türkçe harf sınıfı ve `turkishDwellMeanMs` İngilizcede yok. Python karşılığı `analysis/paragraph/en_keyboard.py`.
- **İngilizce Stroop.** Aynı 24 deneme, kelimeler RED/GREEN/BLUE/YELLOW; tuşlar (D/F/J/K) aynı. Ayrı görev sürümü.
- **Ayrı değerlendirme.** İki dilin özellikleri birbirine karıştırılmaz. `export.sh` hesabın dilini `language` sütununa yazar; `neuralbank_eval.py` ve `verify.py` veride iki dil varsa `--language tr|en` olmadan çalışmaz (`load.filter_language`). `--language all` yalnızca karşılaştırma için, uyarıyla.
- **Risk nedenleri iki dilde.** Sunucu her nedeni Türkçe (`text`) ve İngilizce (`textEn`) yazar (`FeatureLabels`, `PopulationRules`, `RiskReason`); sonuç ekranı ve demo göstergesi arayüz diline göre seçer. Admin paneli Türkçe metni gösterir. Eski kararlarda `textEn` yok, Türkçe görünür.
- **Sentetik İngilizce hesaplar.** `generate.py --english N`: N kullanıcı İngilizce hesap açar, İngilizce paragrafı ABD Q geometrisiyle ve tuş kodlarıyla (`code`) yazar. Hangi kullanıcıların İngilizce olduğu tohumdan; `--english 0` eskisiyle aynı veriyi üretir.

**Yedek.** Neon ücretsiz planda geri alma penceresi 6 saat; zamanlanmış snapshot yok (denendi: plan izin vermiyor). Elle snapshot alınabilir (Neon panelinde Backup & Restore; 2026-12-20'de `manual-2026-12-20-before-new-battery` alındı). Düzenli yedek `pg_dump` ile (macOS: `brew install libpq && brew link --force libpq`), depo kökünde:

```
PGSSLMODE=require PGPASSWORD="$(grep '^DB_PASSWORD=' .env | cut -d= -f2-)" pg_dump -h <neon-host> -U <neon-kullanici> -d neondb --no-owner -Fc -f ~/neuralid-yedek-$(date +%F).dump
```

Veri toplama süresince her gün bir dosya; dosyalar ekibin ortak sürücüsüne. Geri yükleme: `pg_restore --no-owner -d <hedef-bağlantı> <dosya>`.

---

# NeuralBank planı (arşiv, `v2-neuralbank`)

Aşağısı NeuralBank dönemine ait; tarihçe olarak duruyor. Davranışı değişen yerler yukarıda.

Hedef: NeuralID'yi, BioCatch benzeri pasif ve sürekli davranışsal doğrulama yapan bir prototipe dönüştürmek. Kurgusal banka "NeuralBank" (gerçek banka adı ya da logosu yok). Senaryo hesap ele geçirme: biri çalıntı şifreyle girerse davranışından tanınsın.

Kısıtlar: tek kişi, 1 hafta. 5. günden itibaren insanlardan veri toplanacak, yani **4. günün sonunda veri toplanabilir bir sistem** gerekiyor. Analist paneli ve risk nedenleri sona kalabilir.

Durum: plan onaylandı (2026-12-12). 1. adım uygulandı, commit edilmedi. Dal: `feature/neuralbank`.

## 0. ScaledManhattan değişikliğini bu dala almak

- 20 ms MAD tabanı ve kopya özelliklerin skordan çıkarılması `feature/two-per-type` dalındaki **b2560f4** commit'inde ("Harden Scaled Manhattan scoring"). Commit push'lu.
  - 20 ms taban: `ScaledManhattan.MS_MAD_FLOOR`; `FeatureVector.isMillisecondFeature` (`*Ms`, `dwell_*`, `flight_*`).
  - Kopya özellikler: `UNSCORED_FEATURES` (`meanHesitationMs`, `backtrackingFrequency`).
  - Yazma görevlerinde fare özellikleri skorlanmıyor: `isScored(taskType, name)`.
- Bu commit `adc605c` adlı başka bir commit'in üstünde duruyor. O commit görev havuzunu ve `V6__two_tasks_per_cognitive_type.sql` dosyasını getiriyor; NeuralBank'e **gerekmiyor**.
- Cherry-pick atılabilir bir worktree'de denendi: `feature/neuralbank` üzerine **çakışmasız uygulanıyor**. Testler orada çalıştırılmadı.

```bash
git cherry-pick -x b2560f4
(cd backend && ./mvnw test) && (cd analysis && pytest)
```

- Commit `analysis/rescore_p10.py` dosyasını da getiriyor. Zararı yok; istenmezse `git cherry-pick -n` ile alınıp bu dosya çıkarılabilir.
- Taşıdıktan sonra bir uyarlama gerekiyor: `isScored` içindeki `TYPING_TASKS = {TYPING, CODE_ENTRY}` kümesine `LOGIN` eklenmeli. Böylece fare özellikleri girişte skora girmez; DASHBOARD ve TRANSFER'de girer. Bu iş 2. adımda.
- **Migration numarası:** yerel veritabanında yalnızca V1–V5 uygulanmış (`flyway_schema_history`), V6 boşta. NeuralBank migration'ı **V6** oluyor. Karşılığında `feature/two-per-type` dalı bir daha olduğu gibi main'e merge edilmemeli, yoksa iki farklı V6 olur. Görevler kalktığı için o dalın geri kalanına zaten ihtiyaç yok.

## Kapsam

Özellikler:

1. **Pasif ve sürekli izleme:** kayıt/giriş, ana sayfa (bakiye, son işlemler, menü) ve para transferi formu (alıcı, IBAN, tutar, açıklama). Her sayfa bir segment: LOGIN, DASHBOARD, TRANSFER. Mevcut Logger her sayfada çalışıyor; yapıştırma (paste) olayı da kaydediliyor.
2. **Kendi şifresi:** katılımcı ilk girişte kullanıcı adını (katılımcı kodu) ve kendi demo şifresini belirliyor. Şifre yalnızca hash olarak saklanıyor. Şifre ve kullanıcı adı alanlarında tuşun kendisi kaydedilmiyor, yalnızca kategori ve zamanlama (mevcut CODE_ENTRY mantığı).
3. **Kişisel profil:** segment başına, ilk 5 oturumdan (2026-12-16'ya kadar 3); mevcut Scaled Manhattan (20 ms MAD tabanı, kopya özellikler hariç).
4. **Popülasyon kuralları:** şifre ya da IBAN yapıştırma, bot hızında ya da aşırı düzenli yazma, şifreden önce uzun tereddüt.
5. **Risk motoru:** segment skorları ve kurallar → 0–1000 risk skoru, her segment sonunda güncelleniyor. Eşiklere göre aksiyon: geçir / simüle SMS kodu / transferi durdur. Her karar insanın okuyabileceği nedenlerle dönüyor (en çok katkı yapan özellikler ve tetiklenen kurallar). Eşikler yapılandırılabilir.
6. **Analist paneli (`/admin`):** oturum listesi; oturum detayında segment segment risk, karar ve nedenler.
7. **Demo modu (`?demo=1`):** risk göstergesini ve kararları gösteriyor. Veri toplama modunda kararlar yalnızca kaydediliyor; SMS ve durdurma hiç uygulanmıyor, katılımcıya karar gösterilmiyor.

Kaldırılanlar: LOGIC, MATH, PUZZLE, TYPING, MOUSE görevleri ve ilgili arayüz.

Yeniden kullanılanlar: Logger, `logs/sync`, olay tipleri, feature extractor altyapısı (CodeEntry, Typing ve Mouse extractor'larının mantığı), profil ve doğrulama, `analysis/`.

## (a) API

Ayrıntılar, istek/cevap örnekleri ve hata kodları: **[API.md](API.md)**. API'nin tek kaynağı orası; aşağıdaki tablo yalnızca özet.

| Uç nokta | Amaç |
|---|---|
| `POST /auth/register` | İlk girişte hesap (kullanıcı adı = katılımcı kodu, bcrypt hash) |
| `POST /auth/login` | Şifre doğrulama; bank oturumu ve LOGIN segmenti açılır |
| `POST /bank-sessions/{id}/segments` | DASHBOARD ya da TRANSFER segmentini açar |
| `POST /bank-sessions/{id}/segments/{sid}/complete` | Segmenti kapatır; çıkarma, doğrulama ve risk eşzamanlı |
| `POST /bank-sessions/{id}/transfer` | TRANSFER segmentini kapatır, transfer kararını verir |
| `POST /bank-sessions/{id}/step-up`, `…/step-up/verify` | Simüle SMS kodu |
| `POST /bank-sessions/{id}/end` | Çıkış ya da sekme kapanışı |
| `GET /bank/instructions` | Transfer açıklama metni (tek kaynak backend) |
| `GET /bank-sessions/{id}/risk` | Demo göstergesi |
| `GET /admin/sessions`, `GET /admin/sessions/{id}`, `GET /admin/risk-config` | Analist paneli (`X-Admin-Token`) |
| `POST /logs/sync` | Değişmeden kalıyor |

Yeni olay tipleri: `FOCUS` (value = alan id'si; sekmeye dönüşte `page`) ve `PASTE` (value = `"<alan>:<karakter sayısı>"`, içerik kaydedilmez).

## (b) Veri modeli ve migration taslağı

**Ana karar: segment mevcut `TaskType` olarak modelleniyor.** LOGIN, DASHBOARD ve TRANSFER birer `task` satırı oluyor. Böylece `task_session`, `behavior_vector`, `participant_profile` ve `session_verification` tabloları ve `(participant, task_type)` anahtarlı profil kodu **değişmeden** segment başına çalışıyor. API'de "task" kelimesi geçmiyor, yalnızca "segment".

`task_session.participant_id` her zaman **hesap sahibini** gösteriyor; profil ve skor onun profiline göre yapılıyor. Klavyedeki gerçek kişi (`actor`) bank oturumunda tutuluyor. Saldırgan denemelerinin profile karışmaması için bu ayrım şart.

```sql
-- V6__neuralbank.sql
-- Eski görev tipleri CHECK'lerde kalıyor (eski oturumlar onlara bağlı), yalnızca active=false.

-- 1. Segment tipleri
ALTER TABLE task DROP CONSTRAINT chk_task_type;
ALTER TABLE task ADD CONSTRAINT chk_task_type CHECK (task_type IN
  ('LOGIC','MATH','PUZZLE','TYPING','MOUSE','CODE_ENTRY','LOGIN','DASHBOARD','TRANSFER'));
-- participant_profile.chk_profile_task_type ve session_verification.chk_verification_task_type için aynı değişiklik

UPDATE task SET active = false;
INSERT INTO task (task_id, task_type, difficulty, content, correct_answer, active) VALUES
  ('aaaaaaaa-0000-0000-0000-000000000001','LOGIN',    1,'NeuralBank giriş',    'DONE', true),
  ('aaaaaaaa-0000-0000-0000-000000000002','DASHBOARD',1,'NeuralBank ana sayfa','DONE', true),
  ('aaaaaaaa-0000-0000-0000-000000000003','TRANSFER', 1,'NeuralBank transfer', 'DONE', true);

-- 2. Yeni olay tipleri
ALTER TABLE interaction_event DROP CONSTRAINT chk_event_type;
ALTER TABLE interaction_event ADD CONSTRAINT chk_event_type CHECK (event_type IN
  ('KEYSTROKE','DELETION','PAUSE','MOUSE_CLICK','KEY_UP','MOUSE_MOVE','MOUSE_DOWN','MOUSE_UP','FOCUS','PASTE'));

-- 3. Demo hesabı: kullanıcı adı saklanmaz (participant_id = UUIDv5(kod)), yalnızca bcrypt hash
CREATE TABLE bank_account (
  participant_id UUID PRIMARY KEY REFERENCES participant (participant_id),
  password_hash  VARCHAR(100) NOT NULL,
  created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 4. Bir giriş ziyareti = bir bank oturumu
CREATE TABLE bank_session (
  bank_session_id UUID PRIMARY KEY,
  account_id      UUID NOT NULL REFERENCES bank_account (participant_id),  -- iddia edilen kimlik
  actor_id        UUID NOT NULL REFERENCES participant (participant_id),   -- klavyedeki gerçek kişi
  genuine         BOOLEAN GENERATED ALWAYS AS (account_id = actor_id) STORED,
  mode            VARCHAR(12) NOT NULL CHECK (mode IN ('COLLECTION','DEMO')),
  status          VARCHAR(12) NOT NULL DEFAULT 'ACTIVE'
                  CHECK (status IN ('ACTIVE','COMPLETED','BLOCKED','ABANDONED')),
  step_up_passed  BOOLEAN NOT NULL DEFAULT false,
  transfer_status VARCHAR(16) NULL CHECK (transfer_status IN ('COMPLETED','PENDING_STEP_UP','BLOCKED')),
  started_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  ended_at        TIMESTAMPTZ NULL
);
CREATE INDEX ix_bank_session_started ON bank_session (started_at DESC);

-- 5. Segment = task_session; eski satırlarda NULL
ALTER TABLE task_session ADD COLUMN bank_session_id UUID NULL REFERENCES bank_session (bank_session_id);
CREATE UNIQUE INDEX uq_segment_per_bank_session ON task_session (bank_session_id, task_id)
  WHERE bank_session_id IS NOT NULL;

-- 6. Her segment sonunda risk kararı
CREATE TABLE risk_assessment (
  session_id      UUID PRIMARY KEY REFERENCES task_session (session_id),
  bank_session_id UUID NOT NULL REFERENCES bank_session (bank_session_id),
  segment         VARCHAR(20) NOT NULL,
  profile_status  VARCHAR(12) NOT NULL CHECK (profile_status IN ('ENROLLING','SCORED','UNSCORED')),
  behavior_score  DOUBLE PRECISION NULL,          -- Scaled Manhattan (ENROLLING'de NULL)
  segment_risk    INT NULL CHECK (segment_risk BETWEEN 0 AND 1000),
  rule_points     INT NOT NULL DEFAULT 0,
  risk_score      INT NOT NULL CHECK (risk_score BETWEEN 0 AND 1000),  -- bu segmentten sonraki birikimli değer
  action          VARCHAR(10) NOT NULL CHECK (action IN ('ALLOW','STEP_UP','BLOCK')),
  rules_fired     TEXT[] NOT NULL DEFAULT '{}',   -- SQL ile analiz için
  reasons         JSONB NOT NULL,                 -- [{kind,feature|rule,contribution|points|riskScore,text,…}]
  config          JSONB NOT NULL,                 -- kullanılan eşik/kural puanları (yeniden üretilebilirlik)
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_risk_bank_session ON risk_assessment (bank_session_id);

-- 7. Simüle SMS
CREATE TABLE step_up_challenge (
  challenge_id    UUID PRIMARY KEY,
  bank_session_id UUID NOT NULL REFERENCES bank_session (bank_session_id),
  code            CHAR(6) NOT NULL,               -- simüle, gerçek SMS yok
  attempts        INT NOT NULL DEFAULT 0,
  expires_at      TIMESTAMPTZ NOT NULL,
  verified_at     TIMESTAMPTZ NULL
);
```

### Modelin davranışı

- **Profil için gereken oturum sayısı** yapılandırılabilir: mevcut `neuralid.verification.enroll-sessions` (varsayılan 5; 2026-12-16'ya kadar 3), segment başına uygulanıyor. Önceden 3 oturumla kurulmuş profiller olduğu gibi kalır.
- **Profile giren oturumlar:** profil yalnızca `genuine = true AND mode = 'COLLECTION'` olan oturumlardan kuruluyor. `VerificationService.findForParticipant` sorgusuna bu join ekleniyor. Saldırgan oturumları ve demo oturumları profile hiç girmiyor.
- **Risk formülü** (değerler `neuralbank.risk.*` altında, değiştirilebilir):
  - Segment skoru alan bazında ağırlıklı: önce her alanın (`rcpt_`, `iban_`, `amt_`, `desc_`, ortak; LOGIN'de yalnızca `user_`, `pwd_`; yapıştırma ve sekme sayısı orada skora girmez) kendi ortalama katkısı, sonra alanların ortalaması. Yoksa TRANSFER'de özelliklerin ~50'si açıklamadan geldiği için skoru o alan belirlerdi. `session_verification.score` da bu skordur. 3.0 eşiği düz ortalamaya göre seçilmişti; yeniden kalibrasyon `analysis/neuralbank_eval.py`'nin EER eşiğiyle, yeterli saldırgan oturumu toplandıktan sonra yapılacak (aşağıda "Analiz").
  - Segment riski: `segmentRisk = round(1000 · min(score / (2·threshold), 1))`. Bu formülde mevcut 3.0 eşiği 500'e denk geliyor.
  - Davranış riski: o ana kadar skorlanmış segmentlerin ağırlıklı ortalaması (LOGIN 0.35, DASHBOARD 0.15, TRANSFER 0.5; skorlanmamış segmentin payı diğerlerine dağılır).
  - Toplam risk: `min(1000, davranış riski + kural puanları)`. Kural puanları oturum boyunca birikir, ama bir kural oturumda en fazla bir kez puan verir (birden fazla segmentte tetiklenirse yüksek olan puan). `rules_fired` segmentte tetiklenenler, `rule_points` segmentin toplama eklediği puandır; `risk_score` birikimlidir.
  - **Toplam risk düşmez** (`neuralbank.risk.monotonic=true`, varsayılan): `risk_score = max(önceki toplam risk, yeni ağırlıklı ortalama + kural puanları)`. Yoksa girişte BLOCK alan bir saldırgan, sakin geçen ana sayfa ve transferle ortalamayı SMS'e indirebiliyordu (ör. 916 → 805 → 784). Önceki değer korunduğunda nedenlerin başında `PEAK` nedeni (en yüksek değere ilk ulaşılan segment) ve o segmentin özellik nedenleri yer alır. `false` ile eski davranış (yalnızca ağırlıklı ortalama).
  - Aksiyon: 500'ün altı ALLOW, 500 ve üstü STEP_UP, 800 ve üstü BLOCK. BLOCK yalnızca transferde uygulanıyor.
  - **Aksiyonlar yalnızca DEMO modunda uygulanıyor.** COLLECTION modunda karar `risk_assessment`'a yazılıyor ama istemciye her zaman `ALLOW` dönüyor; SMS adımı ve transfer durdurma hiç yok. Böylece toplanan davranış verisi müdahaleyle bozulmuyor.
  - SMS doğrulaması bir kez geçildiyse yeniden istenmiyor; transferdeki BLOCK yine uygulanıyor. Transferden önceki BLOCK da SMS demek.
  - 3 hatalı koddan sonra oturum BLOCKED olur. Hatalar oturum boyunca sayılır; yeni kod istemek hakkı yenilemez. `risk_assessment.action` her zaman eşiklerin verdiği ham karardır.
  - **Backfill:** `./mvnw spring-boot:run -Dspring-boot.run.arguments=backfill-risk` COLLECTION oturumlarının skorunu ve riskini güncel ayarlarla yeniden yazar; profillere ve özellik vektörlerine dokunmaz, ikinci çalıştırma hiçbir satırı değiştirmez. DEMO kararları uygulanmış olduğundan olduğu gibi kalır.
- **Popülasyon kuralları** (profil gerektirmiyor, kayıt aşamasında da çalışıyor):

  | Kural | Koşul | Puan |
  |---|---|---|
  | `PASTE_PASSWORD` | şifre alanına yapıştırma | +350 |
  | `PASTE_IBAN` | IBAN alanına yapıştırma | +150 (gerçek kullanıcı da yapıştırır, zayıf sinyal) |
  | `BOT_TYPING` | bir alanda en az 8 flight varken flight ortalaması < 25 ms ya da değişim katsayısı < 0.08 | +400 |
  | `PASSWORD_HESITATION` | şifre alanına odaklandıktan sonra ilk tuşa kadar > 5000 ms | +150 |

- **Nedenler:** en çok katkı yapan 3 özellik (katkısı en az 2 MAD olanlar) ve tetiklenen kurallar (önceki segmentlerinkiler dahil). Okunur etiketler (`FeatureLabels` haritası, ör. `pwd_flightMeanMs` → "Şifre yazma ritmi") metin olarak yazılıyor.
- **Tuş değerleri:** kullanıcı adı, şifre, alıcı, IBAN ve tutar alanlarında yalnızca kategori. **Açıklama alanında ham tuş** tutuluyor: katılımcı talimat kartındaki sabit, kurgusal metni yazıyor, yani içerik kişisel veri değil. Bu alanda Typing extractor'ın karakter başına `dwell_*` ve çift başına `flight_*` özellikleri kullanılıyor.
- **Özellik setleri:** olaylar `FOCUS` işaretlerinden alanlara bölünüyor. Her alana mevcut `CodeEntryFeatureExtractor` mantığı uygulanıyor ve özellik adlarına önek ekleniyor: `user_*`, `pwd_*`, `iban_*`, `amt_*`, `rcpt_*`, `desc_*`.
  - Kategori çiftleri (ör. `flight_DIGIT_DIGIT`) Typing extractor mantığından geliyor. Adları `flight_` ile başladığı için 20 ms tabanı bunlara kendiliğinden uygulanıyor.
  - Bunlara `pasteCount` ve `tabSwitchCount` ekleniyor. Bu ikisi `FeatureVector.COUNT_FEATURES` kümesine girmeli.
  - DASHBOARD'da ortak özellikler (fare hızı ve düzlüğü, ilk eylem gecikmesi) ve Mouse extractor'ın hedefe hareket süresi (menü tıklaması) kullanılıyor.
- **Kayıt ekranı** LOGIN segmenti sayılmıyor (yeni şifre, iki kez yazılıyor; davranış girişten farklı) ve kaydedilmiyor.
- **Ana sayfa verisi** (bakiye, son işlemler) sahte; istemcide, katılımcı koduna göre tohumlanarak üretiliyor. Sunucu uç noktası yok.

## (c) Uygulama sırası

| # | Adım | Bağımsız test | Süre |
|---|---|---|---|
| 1 ✅ | Cherry-pick (b2560f4) ve V6 migration. Enum'lar (`TaskType` +3, `EventType` +FOCUS/PASTE). LOGIC/MATH/PUZZLE extractor'ları, `TaskController` ve görev seçimi kaldırılıyor. TYPING/MOUSE/CODE_ENTRY extractor'ları 2. adımda yeniden kullanılacağı için şimdilik kalıyor. Enum değerleri eski veriyi okuyabilmek için kalıyor. | `./mvnw test`; Flyway'in temiz bir veritabanına ve mevcut veritabanına uygulanması; eski oturumların hâlâ okunabilmesi | 3 sa |
| 2 ✅ | Segment extractor'ları: alanlara bölme, LOGIN/DASHBOARD/TRANSFER extractor'ları, `isScored` uyarlaması (`LOGIN`'de fare skorlanmaz) | Sentetik olay listeleriyle birim testleri (mevcut `FeatureExtractorTest` deseni) | 5 sa |
| 3 ✅ | Backend API: register/login (`spring-security-crypto` ile BCrypt, Java UUIDv5), bank_session, segment başlatma ve kapatma (eşzamanlı extract ve verify), profile yalnızca genuine COLLECTION oturumlarının girmesi. Bu adımda kararlar hep ALLOW. | MockMvc ve servis testleri: register → login → 3 segment → `behavior_vector` ve `session_verification` satırları oluşuyor; saldırgan oturumu profile girmiyor | 6 sa |
| 4 ✅ | Frontend kayıt altyapısı: `data-nid-sensitive` işaretli alanlarda kategori, `FOCUS` (sekmeye dönüşte `page` dahil) ve `PASTE` olayları, login tamponu (`CodeEntryBuffer` genelleştirilerek) | Vitest: hassas alanda ham tuş hiç çıkmıyor; PASTE değeri içerik taşımıyor | 3 sa |
| 5 ✅ | NeuralBank sayfaları: onay ve kendi kodu (actor), kayıt, giriş, ana sayfa, transfer formu, bitiş ekranı. Eski görev arayüzü ve `POST /sessions/start`, `/submit`, `/abandon` siliniyor. Gerçek `bankApi` istemcisi (`syncEvents` = `/logs/sync` dahil) mock'un yerine bağlanıyor; açıklama metni `GET /bank/instructions`'tan okunuyor. Talimat kartı her oturumda aynı (ör. "Market harcamasını bul, X'e 250 TL gönder"). | Elle uçtan uca deneme ve SQL kontrol listesi (segment sayıları, `FOCUS`/`PASTE` olayları, şifre alanında ham tuş yok); akış durum makinesi için Vitest | 8 sa |
| — | **4. gün sonu: veri toplanabilir.** 2 kişiyle pilot (biri gerçek kullanıcı, biri saldırgan) ve analiz için export denemesi. | | 2 sa |
| 6 ✅ | Risk motoru: kurallar, 0–1000 eşleme, aksiyon, nedenler, `risk_assessment` tablosu, yapılandırma. Ayrıca toplanmış oturumlar için yeniden skorlama (backfill) komutu: ham olaylar saklandığı için 5. günden önceki veriler de sonradan skorlanabiliyor. | Tablo tabanlı birim testleri (kural tetikleme, sınır değerler, ağırlıklandırma); backfill çıktısının ikinci çalıştırmada aynı kalması | 6 sa |
| 7 ✅ | Simüle SMS doğrulaması, transferin durdurulması (yalnızca DEMO modu), `?demo=1` risk göstergesi ve karar paneli | MockMvc (yanlış kod, süre aşımı, 3 hata sonrası BLOCK); demo ve veri toplama modlarında cevap alanları | 4 sa |
| 8 ✅ | `/admin` paneli (liste ve segment detayı, token koruması) ve analiz uyarlaması: `export.sh`'a `genuine`/`actor`/`mode` sütunları, gerçek kullanıcı ile saldırgan arasında segment bazında EER, eşik kalibrasyonu | MockMvc (401, filtreler); `analysis/` altında pytest | 6 sa |

**Takvim**

| Gün | İş |
|---|---|
| 1 | Adım 1–2 |
| 2 | Adım 3 |
| 3 | Adım 4–5 |
| 4 | Adım 5'in kalanı, pilot |
| 5 | Adım 6 (veri toplama başlıyor) |
| 6 | Adım 7 |
| 7 | Adım 8 |

Toplam yaklaşık 43 saat.

### Analiz (8. adım)

- `analysis/export.sh` segment başına bir satır yazar: yalnızca COLLECTION oturumları, risk kararı olan ve ENROLLING olmayan segmentler. Sütunlar: `participant_id` (hesap), `actor`, `genuine`, `mode`, `bank_session_id`, `segment`, `profile_status`, `behavior_score`, `segment_risk`, `rule_points`, `risk_score`, `action`, `rules_fired` ve özellik vektörü.
- `analysis/neuralbank_eval.py`: LOGIN, DASHBOARD, TRANSFER için davranış skorunda, SESSION için oturumun toplam riskinde (son segmentin `risk_score`'u) gerçek kullanıcı ile saldırgan karşılaştırması. Hesaplar birlikte (pooled) değerlendirilir. Çıktı: EER, EER eşiği, AUC, mevcut eşiklerde (3.0 ve 500) FRR/FAR, dağılım ve ROC grafikleri.
- Kalibrasyon: segmentlerdeki EER eşiği `neuralid.verification.threshold` adayı, SESSION'daki `neuralbank.risk.step-up-at` adayı. Değiştirince backfill (`backfill-risk`) çalıştırılıp analiz tekrarlanır. 3'ten az saldırgan oturumuyla betik uyarır; o durumda eşik değiştirilmemeli.

### Veri toplama protokolü

- **Kişi başı 7 gerçek oturum:** ilk 5'i profili kuruyor (`enroll-sessions=5`), sonraki 2'si doğrulama oturumu: gerçek kullanıcı skorlarını (yanlış ret oranı) veriyor. Oturumlar arka arkaya yapılırsa profil fazla dar çıkar; oturumlar arasına mola konmalı.
- **Kişi başı 1–2 saldırgan girişi:** her katılımcı, profili kurulmuş (5 oturumu tamamlanmış) başka bir katılımcının hesabına 1–2 kez girer. Profil kurulmadan yapılan saldırgan girişi ENROLLING olur ve analizde kullanılmaz (`export.sh` dışarıda bırakır). Hedefler, her hesaba en az bir saldırgan girişi düşecek şekilde dağıtılmalı; `neuralbank_eval.py` 3'ten az saldırgan oturumunda uyarı verir.
- **Sıra:** önce herkes 5 profil oturumunu tamamlar; doğrulama ve saldırgan oturumları ondan sonra, karışık sırayla yapılır.
- Saldırgan denemesi: B katılımcısına A'nın kullanıcı adı ve şifresi veriliyor; B, onay ekranına kendi kodunu (actor), giriş ekranına A'nın bilgilerini yazıyor. `genuine` sütunu bu ikisinden hesaplanıyor.
- **Demo şifresi** en az 10 karakter, harf ve rakam içermeli (kayıtta hem arayüz hem backend doğrular). Uzun ve karışık şifre daha çok tuş ve geçiş, yani daha ayırt edici bir giriş davranışı demek.
- Katılımcılara gerçek şifrelerini **kullanmamaları** açıkça söylenmeli, çünkü şifre saldırgan senaryosu için başka katılımcılara verilecek. Bu, onay metnine eklenmeli.
- Veri toplama yeni, boş bir veritabanında yapılıyor; eski görev verisi (7 katılımcı, 155 oturum) ayrı kalıyor.
- Tarayıcının şifre otomatik doldurması kapatılmalı, yoksa tuş olayı oluşmuyor. Şifre alanlarında `autocomplete="new-password"` kullanılıyor (Chrome `off` değerini şifre alanlarında bazen yok sayıyor); pilotta yine de kontrol edilmeli.

## Kararlar (2026-12-12)

1. **Veri toplama modunda SMS ve durdurma uygulanmıyor;** kararlar yalnızca kaydediliyor. Aksiyonlar yalnızca DEMO modunda.
2. **Transfer açıklaması** talimat kartındaki sabit, kurgusal metin; bu alanda ham tuş tutuluyor. Diğer transfer alanlarında yalnızca kategori.
3. **Veritabanı:** veri toplama için yeni, sıfırlanmış bir veritabanı.
4. **Profil için gereken oturum sayısı** yapılandırılabilir (`neuralid.verification.enroll-sessions`, varsayılan 5; 2026-12-16'da 3'ten yükseltildi).
5. **Protokol:** kişi başı 5 profil + 2 doğrulama oturumu ve başkasının hesabına 1–2 saldırgan girişi (2026-12-16; önceden 5 gerçek oturum).
6. **Demo şifresi** en az 10 karakter, harf ve rakam (2026-12-16; önceden 6 karakter).
