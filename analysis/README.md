# NeuralID – kişi bazlı doğrulama analizi

Backend'in çıkardığı davranış vektörleriyle "bu oturum bu kişiye mi ait?" sorusunu
değerlendiren çevrimdışı pipeline. `backend/` ve `frontend/`'den bağımsızdır.

> ⚠️ **Sentetik veri sonuçları anlamsızdır.** `synthetic.py` her kişiye ayrı bir ortalama
> verir ve oturumları etrafında gürültülü üretir; ayrılabilirliği doğrudan `--noise`
> belirler. Sentetik EER'ler yalnızca pipeline'ın uçtan uca çalıştığını gösterir;
> davranışsal biyometri hakkında bir iddia olarak raporlanmamalıdır.

## Kurulum

```bash
cd analysis
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
```

## NeuralBank: gerçek kullanıcı ve saldırgan (EER, eşik)

```bash
# 1) Veriyi dışa aktar (neuralid-db container'ı çalışıyor olmalı)
./export.sh                                   # -> data/vectors.csv

# 2) Değerlendir
.venv/bin/python neuralbank_eval.py           # data/vectors.csv, yalnızca gerçek katılımcılar
.venv/bin/python neuralbank_eval.py --source synthetic          # yalnızca simüle katılımcılar (synthetic/generate.py)
.venv/bin/python neuralbank_eval.py --source all                # gerçek + sentetik
.venv/bin/python neuralbank_eval.py --language en               # yalnızca İngilizce hesaplar
.venv/bin/python neuralbank_eval.py --fake                      # CSV olmadan bellekte sahte veriyle deneme
.venv/bin/python neuralbank_eval.py --behavior-threshold 3.0 --step-up-at 500 --min-attackers 3
```

`export.sh` segment başına bir satır yazar: risk kararı olan ve **ENROLLING olmayan** segmentler, her iki
modda (COLLECTION, DEMO); `in_profile` sütunu segmentin profili kuran oturumlardan biri olup olmadığını söyler.
Başka bir veritabanı için `DB_NAME`, `DB_USER`, `OUT_FILE` ortam değişkenleri.

`neuralbank_eval.py` mevcut bataryayı değerlendirir: `LOGIN`, `PARAGRAPH`, `DIGIT_CODE`, `MOUSE_TARGET`,
`MOUSE_SLIDER`, `MOUSE_TRACE`, `STROOP` (davranış skoru) ve birleşik `SESSION` (toplam risk). Her kırılımda FAR,
FRR, EER, ROC-AUC ve mevcut eşikte precision / recall / F1 (pozitif sınıf saldırgan). Varsayılan yalnızca
COLLECTION; DEMO için `--modes COLLECTION,DEMO`. Profili kuran oturumlar (ENROLLING ya da `in_profile`)
değerlendirmeye hiç girmez. Gerçek ve sentetik veri ayrı dosyalara yazılır (`neuralbank_eval_<kaynak>.*`);
gerçek veride hesap ya da gerçek kullanıcı oturumu azsa tabloda **VERİ YETERSİZ** uyarısı çıkar.

Aşağıdaki eski açıklama LOGIN / DASHBOARD / TRANSFER içindir; kırılımlar artık yukarıdaki gibidir. Sütunlar: `participant_id` (hesap sahibi), `actor`
(klavyedeki kişi), `genuine`, `mode`, `bank_session_id`, `session_id`, `segment`, `submitted_at`,
`profile_status`, `behavior_score`, `segment_risk`, `rule_points`, `risk_score`, `action`,
`rules_fired`, `feature_names`, `features`. `load.py` bunları tipler (`genuine` → bool, skorlar →
float, boş → NaN) ve `task_type`'ı `segment`'in kopyası olarak ekler.

`neuralbank_eval.py` dört kırılımda gerçek kullanıcı ile saldırgan skorlarını karşılaştırır:

| Kırılım | Skor |
|---|---|
| `LOGIN`, `DASHBOARD`, `TRANSFER` | segmentin davranış skoru (`behavior_score`, Scaled Manhattan); skoru boş (UNSCORED) olanlar atlanır |
| `SESSION` | oturumun toplam riski: son segmentin birikimli `risk_score`'u (0–1000, kural puanları dahil) |

- Karar kuralı: skor ≥ eşik → reddet. Pozitif sınıf saldırgan. EER `verify.compute_eer` ile,
  tüm hesaplar birlikte (pooled): hesap başına saldırgan oturumu kişi başı EER için çok az.
- **EER eşiği kalibrasyon önerisidir:** segmentlerde `neuralid.verification.threshold`
  (segment riski 500'e denk gelen skor), `SESSION`'da `neuralbank.risk.step-up-at`. Tabloda
  ayrıca mevcut eşiklerdeki (`--behavior-threshold`, `--step-up-at`) FRR ve FAR var.
- Bir kırılımda `--min-attackers`'tan (varsayılan 3) az saldırgan oturumu varsa uyarı verir ama
  çalışır; hiç saldırgan ya da gerçek kullanıcı skoru yoksa EER `—` (NaN) olur.

Çıktılar `out/` altında, adlarında kaynak etiketiyle (`real`, `synthetic`, `all`, `fake`) ve `--language`
verildiyse dille (ör. `_real_en`): `neuralbank_eval_<etiket>.csv`, `neuralbank_eval_<etiket>.md` (sonuç tablosu
ve uyarılar), `neuralbank_roc_<etiket>.png` (ROC, EER noktaları işaretli), `neuralbank_scores_<etiket>.png`
(dağılımlar, EER ve mevcut eşik çizgileri).

### Türkçe ve İngilizce hesaplar ayrı değerlendirilir

Hesabın içerik dili (`bank_account.language`) paragraf metnini, klavye özelliklerini (İngilizcede Türkçe harf özellikleri yok, harf çiftleri fiziksel tuş konumuna göre) ve Stroop kelimelerini belirler. İki dilin vektörleri aynı modelde birleşirse özellikler farklı metinlerden geldiği için sonuç anlamsız olur. `export.sh` `language` sütununu yazar; veride iki dil varsa `neuralbank_eval.py` ve `verify.py` `--language tr` ya da `--language en` istemeden çalışmaz. Eşik kalibrasyonu her dil için ayrı yapılır; İngilizce katılımcı azsa İngilizce sonuçlar yalnızca gösterge sayılmalı. Sütunu olmayan eski CSV'de hepsi Türkçe sayılır.

## Kişi bazlı doğrulama (verify.py)

```bash
# 1) Gerçek veriyi dışa aktar (neuralid-db container'ı çalışıyor olmalı)
./export.sh                      # -> data/vectors.csv

# 2) Değerlendir
.venv/bin/python verify.py --source csv --enroll 3
.venv/bin/python verify.py --source csv --language en               # yalnızca İngilizce hesaplar
.venv/bin/python verify.py --source synthetic --enroll 3            # varsayılan: 20 kişi, 15 oturum, noise 0.5
.venv/bin/python verify.py --source synthetic --noise 3 --users 30  # zorlaştır

# Testler
.venv/bin/python -m pytest
```

Çıktılar `out/` altına yazılır: `roc_<source>.png`, `eer_summary_<source>.csv`,
`eer_per_user_<source>.csv`.

`data/` ve `out/` git'e girmez: repo public ve CSV'ler katılımcı oturumlarını içerir.

## Dosyalar

| Dosya | Ne yapar |
|---|---|
| `export.sh` | `docker exec neuralid-db psql \copy` ile `risk_assessment` + `task_session` + `bank_session` + `behavior_vector` birleşimini CSV'ye yazar (yukarıda). DB kullanıcı/adı container'ın `$POSTGRES_USER`/`$POSTGRES_DB` env'lerinden okunur. |
| `load.py` | CSV'deki Postgres dizilerini (`feature_names`, `features`, `rules_fired`) ayrıştırıp her özelliği ayrı sütun yapar. NeuralBank biçimini ve eski görev biçimini okur. |
| `synthetic.py` | `generate(...)`: eski görev biçiminde sahte oturumlar. `generate_neuralbank(...)`: export biçiminde sahte NeuralBank segmentleri (gerçek/saldırgan skorları, birikimli risk). |
| `neuralbank_eval.py` | Gerçek kullanıcı ve saldırgan: segment ve oturum bazında dağılım, EER, eşik, ROC, tablo. |
| `synthetic/generate.py`, `synthetic/clear.py` | Simüle katılımcı üreteci (gerçek API üzerinden) ve temizliği; bkz. `docs/PLAN.md`, "Sentetik veri". |
| `verify.py` | Kişi bazlı protokol (zero-effort impostor), modeller, EER, ROC grafiği, CLI. NeuralBank verisinde yalnızca `genuine` satırları kullanır; kırılımlar `ALL`, `LOGIN`, `DASHBOARD`, `TRANSFER`. |
| `rescore_p10.py` | Bir katılımcının oturumlarını (varsayılan P10, taklitçi T5) eski Scaled Manhattan skoru, aday formül değişiklikleri (1: ms tabanı, 2: TYPING grup ağırlığı, 3: kopya özellikleri, 4: yazma görevlerinde fare özellikleri) ve backend'in şimdiki skoruyla (1+3+4) yeniden puanlar. Profil DB'deki `participant_profile`'dan alınır; her DB skorunun eski ya da yeni formülle eşleştiği kontrol edilir. `python3 rescore_p10.py` → `out/rescore_p10.{md,csv}`. Yalnızca standart kütüphane. |
| `cmu_benchmark.py` | Aynı modelleri açık CMU keystroke verisinde makale protokolüyle çalıştırır (aşağıda). |

## Protokol

Her kırılım (`ALL`, `LOGIC`, `MATH`, `PUZZLE`) için ayrı ayrı:

1. Kırılıma ait oturumlar alınır. Özellik kümesi, o kırılımdaki **tüm** oturumlarda
   tanımlı olan özelliklerdir; `ALL` için bu 14 ortak özellik, tipe özel kırılımlarda
   ortak + o tipe özgü özellikler.
2. Her kişinin oturumları `submitted_at`'e göre sıralanır. İlk `k` (varsayılan 3)
   **enrollment**, kalanlar **genuine** test oturumudur.
3. Diğer tüm kişilerin o kırılımdaki oturumları **impostor**'dur.
4. `k + 1`'den az oturumu olan kişi atlanır ve çıktıda nedeniyle listelenir.
5. `StandardScaler` ve model **yalnızca o kişinin enrollment verisine** fit edilir;
   test ve impostor oturumları sadece skorlanır.
6. Her model bir anomali skoru verir (büyük = kişiye benzemiyor). Kişi başına
   EER hesaplanır; tabloda kişiler üzerinden ortalama ± std (popülasyon std'si) verilir.

### Modeller

- **Scaled Manhattan** (Killourhy & Maxion, 2009): `Σ |x_i − μ_i| / MAD_i`; μ ve MAD
  (ortalamaya göre ortalama mutlak sapma) enrollment'tan.
- **One-Class SVM**: RBF çekirdek, `nu=0.5`, `gamma="scale"`; skor = `−decision_function`.
- **Isolation Forest**: 200 ağaç, `random_state=42`; skor = `−score_samples`.

### EER

Karar kuralı: skor ≥ eşik → reddet. FRR = reddedilen genuine oranı, FAR = kabul edilen
impostor oranı. EER, FAR ile FRR'nin kesiştiği değerdir; ROC noktaları arasında
doğrusal interpolasyonla bulunur. ROC grafiği kişi başı eğrilerin ortak FRR
ızgarasında dikey ortalamasıdır.

### Sınırlar

- `k=3` çok az enrollment örneği demek; özellikle One-Class SVM ve Isolation Forest
  bu kadar az veriyle zayıf kalır. `--enroll` ile değiştirilebilir.
- Tipe özel kırılımlarda kişi başına genuine oturum sayısı küçüktür (ör. 5 oturumda
  2); EER o kişi için birkaç olası değerden birini alır ve varyans yüksektir.
- Impostor'lar gerçek bir saldırgan değil, başka katılımcıların doğal oturumlarıdır
  (zero-effort impostor).

## CMU benchmark (açık veriyle doğrulama)

Modellerin ve EER hesabının doğru çalıştığını, sonuçları yayımlanmış bir benchmark ile
karşılaştırarak kontrol eder.

### Veri

51 kişi, `.tie5Roanl` şifresini 8 oturumda toplam 400'er kez yazıyor. Sütunlar:
`subject, sessionIndex, rep`, `H.<tuş>` (basılı tutma = dwell), `DD.<a>.<b>`
(keydown→keydown), `UD.<a>.<b>` (keyup→keydown = flight). Süreler saniye cinsinden.

```bash
mkdir -p data/public
curl -fL -o data/public/DSL-StrongPasswordData.csv \
  https://www.cs.cmu.edu/~keystroke/DSL-StrongPasswordData.csv
md5 data/public/DSL-StrongPasswordData.csv   # 470235f96568f28f9ea0da62234ec857 (sayfadaki değer)
.venv/bin/python cmu_benchmark.py
```

`data/public/`, `data/` üzerinden gitignore'dadır; veri repo'ya girmez, herkes
kaynağından indirir. Veri yoksa `tests/test_cmu.py` atlanır (skip).

### Protokol

Makale ve veri sayfasıyla aynı: her kişi için ilk 200 tekrar enrollment, son 200
genuine test, diğer 50 kişinin ilk 5'er tekrarı impostor (250). Modeller ve EER
`verify.py`'den gelir (`evaluate_model`). Tablodaki std `ddof=1`'dir (makaledeki R `sd()`
ile aynı; `verify.py` tablosundaki `ddof=0`'dan farklı).

Özellik setleri:

- **FULL**: 31 özelliğin hepsi (11 H, 10 DD, 10 UD). Makaleyle karşılaştırma için.
- **SUMMARY**: NeuralID'nin backend özetlerine benzer 4 özellik: `mean(H.*)`,
  `std(H.*)`, `mean(UD.*)`, `std(UD.*)` (popülasyon std'si). UD değerleri negatif
  olabilir (önceki tuş bırakılmadan sonrakine basılması); istendiği gibi dahil edilir.
  Bu, backend'den bir farktır: `AbstractFeatureExtractor.flightTimes` yalnızca
  [0, 2000] ms aralığındaki flight'ları tutar, yani negatif flight hiç oluşmaz.

### Atıf ve lisans

Kevin S. Killourhy and Roy A. Maxion. "Comparing Anomaly-Detection Algorithms for
Keystroke Dynamics," in *Proceedings of the 39th Annual International Conference on
Dependable Systems and Networks (DSN-2009)*, pp. 125–134, Estoril, Lisbon, Portugal,
2009. IEEE Computer Society Press. (Veri sayfasında başlık "Comparing Anomaly Detectors
for Keystroke Dynamics" olarak geçer.)

Veri sayfası: <https://www.cs.cmu.edu/~keystroke/>. Sayfaya göre veri ve değerlendirme
prosedürü serbestçe kullanılabilir; yazarlar yayınlarda makaleye atıf yapılmasını ve
nezaketen, veriyle sonuç yayımlayanların kendilerine haber vermesini rica ediyor.
Açık bir lisans metni (ör. CC) yok; bu yüzden veriyi repo'ya koymuyor, kaynağından
indiriyoruz.

## algo-v2 karşılaştırması (`algo_v2/`)

Backend'in Scaled Manhattan skorunun ve kritik anomali katmanının (gölge mod) Python eşi; leave-one-out,
birleştirme yöntemleri, gölge mod tabloları ve eşik analizi. Hepsi yalnızca okur. Veri repoya girmez (`data/`).
Gerçek veri toplandıkça aynı adımlar yeniden çalıştırılır.

1. Analiz edilecek veritabanı yerel olmalı (Neon'a bağlanılmaz). Ortak veriyle çalışmak için önce Neon'dan
   salt okunur `pg_dump` alınıp yerel geçici bir veritabanına yüklenir, sonra yeni algoritmayla yeniden işlenir:
   `java -jar backend.jar reprocess --neuralid.reprocess.confirm-database=<db>` (DB_URL yerel). Önce saymak için
   `--neuralid.reprocess.dry-run=true` (salt okunur, hiçbir şey yazmaz). Yerel olmayan / Neon veritabanında
   ayrıca `--neuralid.reprocess.allow-shared-database=true` gerekir; yalnızca yayın adımlarında
   (docs/PLAN.md, "algo-v2 yayın adımları").
2. Dışa aktarım (container `neuralid-db`):
   ```bash
   DB_NAME=<db> DB_USER=<rol> ./algo_v2/export_algo.sh               # data/algo_segments.txt, algo_profiles.txt
   DB_NAME=<db> DB_USER=<rol> OUT_FILE=data/vectors_new.csv ./export.sh
   ```
3. Çalıştırma (`analysis/` içinden):
   ```bash
   .venv/bin/python algo_v2/algo_report.py validate        # önce: Python eşi = Java (0 fark olmalı)
   .venv/bin/python algo_v2/algo_report.py report --label <kimlik_öneki>=<Ad> ...
   .venv/bin/python algo_v2/algo_report.py variants         # paragraf: shrinkage k = 0 / 4 / 8
   .venv/bin/python algo_v2/thresholds.py --vectors data/vectors_new.csv [--compare data/vectors_old.csv]
   ```
   `report`: gerçek oturumlar (hesap sahibinin doğrulamaları, saldırılar, profil oturumlarının LOO'su) için
   ağırlıklı ortalama / en yüksek segment / ilk 2 ortalaması / "≥2 segment ≥500" ve kritik karar; sentetik
   veride her yöntemin FRR/FAR'ı ve fare testi yanlış alarmları. `--label` adları yalnızca ekrana yazılır.
4. `validate` fark gösterirse backend'deki kural/aile/taban değişmiştir: `critical_mirror.py` güncellenmeli.
