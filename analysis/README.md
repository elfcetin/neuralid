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

## Çalıştırma

```bash
# 1) Gerçek veriyi dışa aktar (neuralid-db container'ı çalışıyor olmalı)
./export.sh                      # -> data/vectors.csv

# 2) Değerlendir
.venv/bin/python verify.py --source csv --enroll 3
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
| `export.sh` | `docker exec neuralid-db psql \copy` ile `behavior_vector` + `task_session` + `task` birleşimini CSV'ye yazar. Sadece `PROCESSED` ve `dwellMeanMs` içeren (motor özellikli) vektörler. DB kullanıcı/adı container'ın `$POSTGRES_USER`/`$POSTGRES_DB` env'lerinden okunur. |
| `load.py` | CSV'deki Postgres dizilerini (`feature_names`, `features`) ayrıştırıp her özelliği ayrı sütun yapar. |
| `synthetic.py` | `generate(n_users, n_sessions, noise, seed=42)`; `load.py` ile aynı format, backend'le aynı özellik isimleri. |
| `verify.py` | Protokol, modeller, EER, ROC grafiği, CLI. |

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
