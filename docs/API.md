# Davranışsal test bataryası API'si

Durum (2026-12-19, `feature/cognitive-battery`): NeuralBank'in banka senaryosu kaldırıldı, doğrulama mantığı aynen kaldı. Oturum = LOGIN + sırayla yapılandırılan testler (`neuralbank.battery.tests`, varsayılan `PARAGRAPH`). `/transfer` ve `/bank/instructions` kaldırıldı; SMS doğrulaması kodda duruyor ama kapalı (`neuralbank.step-up.enabled=false`). Uç nokta yolları (`/bank-sessions/…`) ve tablo adları (`bank_session`) eski veri ve istemci kırılmasın diye şimdilik aynı. Plan ve gerekçeler: [PLAN.md](PLAN.md).

## Genel kurallar

- Tüm uç noktalar `/api/v1` altında.
- Hatalar mevcut `ApiErrorResponse` biçiminde döner. Biçime bir `code` alanı ekleniyor; eski istemciyi bozmaz:

  ```json
  {"status":409,"error":"Conflict","code":"SEGMENT_OUT_OF_ORDER","message":"..."}
  ```

  Oturum API'si hatalarında ve istek biçimi hatalarında (`VALIDATION`) `code` her zaman vardır; diğer hatalarda (ör. `/logs/sync` 404/409) alan hiç yazılmaz.

- Mevcut `POST /logs/sync` isteğinin alan adı `sessionID` olarak kalıyor (V13'te iki ekleme: isteğe bağlı `code` alanı ve istek başına en çok 5000 olay; aşağıda "Kaldırılanlar ve kalanlar"). Yeni uç noktalarda alan adları `sessionId` biçiminde.
- Form içerikleri sunucuya hiç gitmez. Sunucu yalnızca olayları ve segmentin bittiği bilgisini alır.
- Kullanıcı adı ve şifre alanlarında tuşun kendisi değil, yalnızca kategorisi kaydedilir (`data-nid-sensitive`). Testlerin alanları için kural her testle birlikte belirlenir.
- **Modlar:** `DEMO` modunda karar ve risk bilgisi döner; oturumun son segmentindeki karar demo sonuç ekranıdır (ALLOW "Kimlik doğrulandı", STEP_UP "Şüpheli", BLOCK "Reddedildi"). `COLLECTION` modunda kararlar yalnızca kaydedilir: `action` her zaman `ALLOW`, `risk` her zaman `null`; sonuç gösterilmez, SMS uç noktaları kullanılmaz.

## Olay tipleri (eklemeler)

| Tip | value | Ne zaman |
|---|---|---|
| `FOCUS` | alan id'si (`data-nid-field`): girişte `username`, `password`; testlerde testin alanları | input odak alınca. Odak alan olmayan bir elemana (ör. düğme) geçince olay yok |
| `FOCUS` | `page` | katılımcı başka sekmeden ya da pencereden geri dönünce (`tabSwitchCount`). Fare hareketi gibi, `PAUSE` üretmez ve duraksama sayacını sıfırlamaz |
| `PASTE` | `"<alan>:<karakter sayısı>"`, ör. `"answer:26"` | `paste` olayı (içerik kaydedilmez) |

`KEYSTROKE` ve `KEY_UP` olaylarının value alanı, `data-nid-sensitive` işaretli alanlarda kategori olur (`LETTER`, `DIGIT`, …). Bu, mevcut CODE_ENTRY kuralının aynısı. Kullanıcı adı ve şifre bu işareti taşır.

- `KEY_UP` değerini tuşun **basıldığı** alan belirler: hassas alanda basılıp başka alanda bırakılan tuş kategori olarak gider.
- Yalnızca form alanlarındaki basışlar kaydedilir. Düğmede basılan Enter tuş olayı üretmez (oluşan tıklama `MOUSE_CLICK` olarak görünür).

## Kimlik

### `POST /auth/register`

İlk girişte hesap oluşturur. Yalnızca hesabın sahibi kaydolabilir: `actorCode` ile `username` aynı olmalı. İki kod da karşılaştırılmadan önce kırpılıp büyük harfe çevrilir (`" p07 "` → `P07`); cevaptaki `username` bu hâlidir.

```json
// istek
{"username":"P07","password":"demo-sifre-1","actorCode":"P07","consentGiven":true,"language":"tr"}
// 201
{"participantId":"9b1e…","username":"P07"}
```

`language` (isteğe bağlı): testlerin içerik dili, `tr` ya da `en`. Başka bir değer ya da boş → `tr`. Hesaba yazılır (`bank_account.language`), sonradan değişmez; paragraf ve Stroop görevleri buna göre seçilir.

| Durum | code | Ne zaman |
|---|---|---|
| 400 | `VALIDATION` | şifre 10–64 karakter değil, en az bir harf (Türkçe harfler dahil) ve bir rakam içermiyor ya da UTF-8 olarak 72 bayttan uzun (BCrypt sınırı; Türkçe harfler 2 bayt); ya da kod deseni (`^[A-Z0-9-]{2,20}$`) tutmuyor. Arayüz aynı kuralı gönderimden önce uygular; kayıt formunda şifrenin altındaki "En az 10 karakter / En az bir harf / En az bir rakam" listesi yazdıkça işaretlenir (giriş ekranında yok: giriş bir ölçüm segmenti). Kural yalnızca kayıtta; daha önce kısa şifreyle açılmış hesaplar giriş yapabilir |
| 400 | `CONSENT_REQUIRED` | `consentGiven` true değil |
| 403 | `ACTOR_MISMATCH` | `actorCode` ≠ `username` |
| 409 | `USERNAME_TAKEN` | hesap zaten var |
| 403 | `SYNTHETIC_FORBIDDEN` | `synthetic: true` ama geçerli `X-Admin-Token` yok; hiçbir satır yazılmaz |
| 409 | `SYNTHETIC_MISMATCH` | bu kodla başka türden (gerçek ↔ sentetik) bir katılımcı satırı zaten var |

**Sentetik katılımcı** (`analysis/synthetic/generate.py`): isteğe `"synthetic": true` ve `X-Admin-Token` başlığı eklenir; katılımcı `participant.synthetic = true` olarak açılır. Alan yoksa ya da `false` ise kayıt öncekiyle aynıdır (token gerekmez, gönderilse de katılımcı gerçek kalır).

### `POST /auth/login`

Şifreyi doğrular, bir oturum (`bank_session`) ve onun LOGIN segmentini açar.

```json
// istek
{"username":"P07","password":"demo-sifre-1","actorCode":"P12","consentGiven":true,"mode":"COLLECTION",
 "skipStroop":false}
// 201
{"bankSessionId":"c3d…","loginSegment":{"sessionId":"a10…","segment":"LOGIN","startedAt":"2026-12-16T10:02:11Z"},
 "tests":["PARAGRAPH","DIGIT_CODE","MOUSE_TARGET","MOUSE_SLIDER","MOUSE_TRACE","STROOP"],"stepUpEnabled":false,
 "stroopSkipped":false}
```

- `skipStroop` (isteğe bağlı, yoksa `false`): onay ekranında "Renk görme güçlüğüm var, Stroop testini atla" seçildi. Oturumun sırasından `STROOP` çıkar (`tests`'te yok, açılmaya çalışılırsa 400 `VALIDATION`), oturum Stroop'suz tamamlanır; seçim `bank_session.stroop_skipped`'e yazılır ve cevapta `stroopSkipped` olarak döner. Risk ağırlıkları değişmez: skorlanmamış segmentin payı zaten diğerlerine oranlı dağılır.

- `tests`: LOGIN'den sonra sırayla açılacak testler (`neuralbank.battery.tests`, varsayılan paragraf, kod girişi, üç fare testi ve Stroop; Stroop atlandıysa onsuz); boşsa oturum yalnızca LOGIN'dir.
- Arayüz `tests` dizisi olmayan cevabı (eski backend) reddeder ve hata gösterir; boş batarya saymaz.
- `stepUpEnabled`: SMS doğrulaması açık mı (`neuralbank.step-up.enabled`). Arayüz DEMO'da STEP_UP/BLOCK sonrası yalnızca açıksa SMS ekranına gider.

| Durum | code | Ne zaman |
|---|---|---|
| 400 | `CONSENT_REQUIRED` | `consentGiven` true değil; önce bu kontrol edilir ve hiçbir satır yazılmaz |
| 401 | `INVALID_CREDENTIALS` | kullanıcı yok ya da şifre yanlış; ikisi için aynı mesaj |
| 400 | `VALIDATION` | eksik alan, geçersiz `actorCode` ya da `mode` |
| 409 | `SYNTHETIC_MISMATCH` | hesap ile klavyedeki kişi farklı türden: sentetik hesaba yalnızca var olan sentetik katılımcı, gerçek hesaba yalnızca gerçek (ya da hiç kaydı olmayan yeni) katılımcı girer; hiçbir satır yazılmaz |
| 429 | `TOO_MANY_ATTEMPTS` | isteğe bağlı, uygulanmadı: aynı kullanıcı adıyla 5 dakikada 10 hatalı deneme |

Akışın ayrıntıları:

- `consentGiven`, klavyedeki kişinin (`actorCode`) onay ekranında verdiği açık onaydır ve `participant.consent_given` alanına yazılır. `participant` satırı yoksa oluşturulur (saldırgan rolündeki kişinin hesabı olmayabilir), varsa onay güncellenir. `/auth/register` de aynısını yapar.
- Login sayfasındaki olaylar istemcide `EventBuffer`'da birikir. Başarılı girişten sonra, gönderme anına kadar olanlar `loginSegment.sessionId` ile `/logs/sync`'e gönderilir, ardından segment `complete` edilir. 401 gelirse tampon ve iki alan da temizlenir: deneme baştan yazılır, yoksa kullanıcı adı alanı boş kalıp profili bozardı. Tampon `PAUSE` üretmez.
- Sunucu `participantId = UUIDv5(username, NEURALID_NAMESPACE)` değerini kendisi hesaplar; kullanıcı adının düz hâli saklanmaz. Java'daki karşılığı `participantId.test.js` içindeki sabit örnekle test edilir.

## Oturum ve segmentler

Bir segment bir `task_session` satırıdır: LOGIN ya da bataryadaki bir test (TaskType). Yeni test eklemek = `TaskType` değeri + `FeatureExtractor` + frontend bileşeni (`frontend/src/bank/tests.js`) + `neuralbank.risk.weights.<TEST>` + task satırı için bir migration.

### `POST /bank-sessions/{bankSessionId}/segments`

Sıradaki testin segmentini açar.

```json
// istek
{"segment":"<TEST>"}
// 201
{"sessionId":"d20…","segment":"<TEST>","startedAt":"…","content":"…","language":"tr","seenBefore":false}
```

`language`: içeriğin dili (`tr`, `en`; dile bağlı olmayan testlerde `null`). Hesabın diline göre seçilen görevden gelir.

`seenBefore`: klavyedeki kişi bu testi daha önce bitirdi mi (yarıda bırakılan sayılmaz). İstemci Stroop alıştırmasını yalnızca `false` iken zorunlu tutar.

`content`: testin içeriği (görev satırındaki `task.content`). `PARAGRAPH`'ta yazılacak paragraf; istemci metni buradan alır, tek kaynak sunucudur. Giriş cevabındaki `loginSegment` de bu alanı taşır (anlamı yok, yok sayılır).

| Durum | code | Ne zaman |
|---|---|---|
| 404 | `BANK_SESSION_NOT_FOUND` | |
| 409 | `BANK_SESSION_CLOSED` | oturum ACTIVE değil (tamamlanmış oturum dahil) |
| 409 | `SEGMENT_OUT_OF_ORDER` | sıra LOGIN → `neuralbank.battery.tests` ve her segment bir kez |
| 400 | `VALIDATION` | bataryadaki testlerden biri değil (LOGIN'i `/auth/login` açar; eski `DASHBOARD`/`TRANSFER` de artık açılmaz) |

### `POST /bank-sessions/{bankSessionId}/segments/{sessionId}/complete`

Segmenti kapatır. Özellik çıkarma, doğrulama ve risk hesabı **bu istek içinde, sırayla** yapılır; arka planda iş kalmaz. Sıradaki son segmentse (varsayılan bataryada PARAGRAPH, boş bataryada LOGIN) oturum da `COMPLETED` olur; arayüz ardından "Bitir"de `/finish` çağırır.

`profileStatus`: `ENROLLING` (profil henüz yok ya da bu segment profile girdi) | `SCORED` | `UNSCORED` (doğrulama yapılamadı; `enrolledCount` 0). Profile yalnızca hesap sahibinin COLLECTION oturumları girer; saldırgan ve demo oturumları `enrolledCount`'u artırmaz.

```json
// 200, DEMO modu
{
  "segment":"LOGIN","profileStatus":"SCORED","enrolledCount":5,"requiredSessions":5,
  "action":"BLOCK","nextSegment":null,"sessionCompleted":true,
  "risk":{
    "score":800,"segmentScore":3.9,
    "reasons":[
      {"kind":"FEATURE","segments":["LOGIN"],"feature":"pwd_flightMeanMs","label":"Şifre yazma ritmi",
       "contribution":4.7,"value":212,"profileMean":118,
       "text":"Şifre yazma ritmi: 212 ms, profilde 118 ms (4,7 MAD uzak)"},
      {"kind":"RULE","segments":["LOGIN"],"rule":"PASSWORD_HESITATION","points":150,
       "text":"Giriş: Şifreye başlamadan 9,2 sn beklendi"}
    ]
  }
}
```

- `score`: bu segmentten sonraki birikimli risk (0–1000). `segmentScore`: segmentin Scaled Manhattan skoru; profil yokken `null`, bu durumda risk yalnızca kurallardan gelir.
- `text` Türkçe, `textEn` aynı açıklamanın İngilizcesidir; arayüz seçili dile göre birini gösterir (`flow.reasonText`). `textEn` eklenmeden önce kaydedilmiş nedenlerde yoktur, o zaman `text` gösterilir. Örneklerde kısalık için yalnızca `text` var.
- `reasons`: önce bu segmentin en çok sapan özellikleri, sonra oturumda o ana kadar tetiklenen kurallar. Kural başına tek neden vardır ve bir kez puan verir; `segments` tetiklendiği segmentlerdir, metinde de yazar.
- Toplam risk oturum içinde düşmez (`neuralbank.risk.monotonic`, varsayılan `true`): `score = max(önceki toplam risk, bu segmentten sonra hesaplanan)`. Önceki değer korunduysa `reasons` bir `PEAK` nedeniyle başlar; `segments` en yüksek değere ilk ulaşılan segment, `riskScore` o değerdir. Ardından o segmentin özellik nedenleri, sonra bu segmentinkiler ve kurallar gelir:

  ```json
  {"kind":"PEAK","segments":["LOGIN"],"riskScore":916,
   "text":"En yüksek risk Giriş segmentinde: 916 korunuyor (bu segmentten sonra hesaplanan 784)"}
  ```
- `nextSegment`: sırada açılacak test; sıra bittiyse `null`. `sessionCompleted`: oturum bu segmentle tamamlandı.
- `profile`: oturum bu segmentle tamamlandıysa hesabın profil ilerlemesi (`/finish`'teki gibi), değilse `null`.
- DEMO'da son segmentin `action`'ı demo sonucudur. Akış hiçbir kararda kesilmez; transfer olmadığı için BLOCK da yalnızca sonuçtur. SMS doğrulaması açıksa (`stepUpEnabled`) ve sırada test varsa arayüz STEP_UP/BLOCK'ta SMS ister; SMS geçildiyse sonraki `STEP_UP`'lar `ALLOW` döner, `BLOCK` kalır.
- Risk hesaplanamadıysa akış kesilmez: `action` `ALLOW`, `risk` `null`.

```json
// 200, COLLECTION modu: karar yalnızca kaydedilir; action hep ALLOW, risk hep null
{"segment":"LOGIN","profileStatus":"ENROLLING","enrolledCount":1,"requiredSessions":5,"action":"ALLOW","risk":null,
 "nextSegment":null,"sessionCompleted":true,"profile":{"completedSessions":1,"requiredSessions":5,
 "profileReady":false,"completedNow":false,"incompleteTests":[]}}
```

| Durum | code | Ne zaman |
|---|---|---|
| 404 | `BANK_SESSION_NOT_FOUND` / `SEGMENT_NOT_FOUND` | |
| 409 | `SEGMENT_NOT_ACTIVE` | segment zaten kapalı; istemci tekrar gönderimde bunu başarı sayabilir (mevcut submit davranışı gibi) |
| 500 | `EXTRACTION_FAILED` | segment FAILED olur (son segmentse oturum yine COMPLETED); istemci ALLOW gibi devam eder, sıradaki testi giriş cevabındaki listeden bilir |

### `POST /bank-sessions/{bankSessionId}/finish`

Arayüzdeki "Bitir". Sıradaki tüm segmentler gönderildiyse (SUBMITTED, PROCESSED ya da FAILED) oturum `COMPLETED` olur. Son segmentin `complete`'i bunu zaten yapar; bu istek akışın sonunu sunucuya açıkça bildirir. Tekrar çağrı 200 döner.

```json
// 200
{"status":"COMPLETED",
 "profile":{"completedSessions":3,"requiredSessions":5,"profileReady":false,"completedNow":false,
            "incompleteTests":[{"test":"STROOP","completedSessions":2,"skippedThisSession":true}]}}
```

`profile`: hesabın profil ilerlemesi, bitiş ekranında iki modda da gösterilir. Sayım profil kuralıyla aynıdır: yalnızca hesap sahibinin kendi yaptığı COLLECTION oturumları (demo ve başkasının oturumu sayılmaz), görevin güncel sürümünde. Klavyedeki kişi hesap sahibi değilse (saldırgan rolü) `null`: hesabın bilgisi başkasına dönmez.

- `completedSessions`: profile giren oturum (Stroop gibi atlanabilen testler hariç, testlerin en azı), en fazla `requiredSessions` (`neuralid.verification.enroll-sessions`).
- `profileReady`: atlanamayan her testin profili var. `completedNow`: profil bu oturumla oluştu.
- `incompleteTests`: en ileri testin gerisinde kalan testler, kendi sayılarıyla; `skippedThisSession`: bu oturumda atlandı (renk görme güçlüğü).

| Durum | code | Ne zaman |
|---|---|---|
| 404 | `BANK_SESSION_NOT_FOUND` | |
| 409 | `SESSION_NOT_FINISHED` | açılmamış test var ya da bir segment açık (STARTED) veya yarım bırakılmış (ABANDONED); oturum değişmez |
| 409 | `BANK_SESSION_CLOSED` | oturum BLOCKED |

### `POST /bank-sessions/{bankSessionId}/step-up`

**Şimdilik kapalı** (`neuralbank.step-up.enabled=false`): iki uç nokta da 409 `STEP_UP_DISABLED` döner. Kod silinmedi; açılınca aşağıdaki gibi çalışır.

Simüle SMS kodu üretir; önceki kodlar geçersiz olur. SMS gerçek değil, o yüzden kod cevapta döner. Geçerlilik süresi `neuralbank.step-up.code-ttl` (3 dk). Yalnızca DEMO modunda; COLLECTION oturumunda 409 `DEMO_ONLY`. Aynısı `…/step-up/verify` için de geçerli.

```json
// 201
{"challengeId":"f1…","simulatedCode":"482913","expiresAt":"…"}
```

### `POST /bank-sessions/{bankSessionId}/step-up/verify`

```json
// istek
{"challengeId":"f1…","code":"482913"}
// 200
{"verified":true}
```

Oturum doğrulanmış sayılır (`step_up_passed`) ve açık kalır; sıradaki teste geçilir.

| Durum | code | Ne zaman |
|---|---|---|
| 422 | `WRONG_CODE` | gövdede `attemptsLeft` |
| 410 | `CHALLENGE_EXPIRED` | süresi dolmuş, yenisiyle değiştirilmiş ya da kullanılmış kod; deneme hakkından düşmez |
| 429 | `TOO_MANY_ATTEMPTS` | 3. hatada (`neuralbank.step-up.max-attempts`); oturum `BLOCKED` olur (demo sonucu "Reddedildi"). Hatalar oturum boyunca sayılır, yeni kod hakkı yenilemez |
| 400 | `VALIDATION` | `challengeId` yok ya da kod 6 rakam değil |
| 404 | `BANK_SESSION_NOT_FOUND` / `CHALLENGE_NOT_FOUND` | |
| 409 | `BANK_SESSION_CLOSED` | oturum ACTIVE değil (`/step-up` için de) |
| 409 | `STEP_UP_DISABLED` | `neuralbank.step-up.enabled=false` (varsayılan) |

### `POST /bank-sessions/{bankSessionId}/end`

Çıkış ya da sekme kapanışı. Açık segmentler ve ACTIVE oturum ABANDONED olur; COMPLETED ya da BLOCKED oturum değişmez. Cevap 204; tekrar çağrı da 204 döner. Oturum yoksa 404 `BANK_SESSION_NOT_FOUND`.

### `GET /bank-sessions/{bankSessionId}/risk`

Demo göstergesi, karar paneli ve sonuç ekranının nedenleri. Arayüz her segment sonunda ve SMS doğrulamasından sonra okur. COLLECTION oturumunda 404 `BANK_SESSION_NOT_FOUND`.

```json
// 200
{
  "score":500,"segmentScore":null,"action":"STEP_UP",
  "reasons":[{"kind":"RULE","segments":["LOGIN"],"rule":"PASTE_PASSWORD","points":350,"text":"Giriş: Şifre yazılmadı, yapıştırıldı"}],
  "stepUpPassed":false,"stepUpAt":500,"blockAt":800,
  "segments":[
    {"segment":"LOGIN","profileStatus":"ENROLLING","behaviorScore":null,"segmentRisk":null,
     "rulePoints":350,"riskScore":350,"action":"ALLOW"}
  ]
}
```

`score`, `segmentScore` ve `reasons` son kapanan segmentindir; henüz karar yoksa `score` ve `action` `null`. Üstteki `action` uygulanan aksiyondur (SMS geçildiyse `STEP_UP` yerine `ALLOW`, oturum durdurulduysa `BLOCK`); tamamlanmış oturumda demo sonucudur. `segments[]` açılış sırasıyla; `segments[].action` eşiklerin verdiği karardır. `transferStatus` alanı kaldırıldı.

## Analist

Arayüz: `/admin` (aynı frontend, ayrı sayfa). Tüm `/admin` uç noktaları `X-Admin-Token` başlığı ister. Değer `application.properties`'teki `neuralbank.admin.token` (varsayılan `neuralbank-demo-admin`; `.env`'de `NEURALBANK_ADMIN_TOKEN` ile değiştirilir; ortak veritabanına bağlıyken varsayılan kalırsa backend açılışta uyarı yazar, bkz. PLAN.md "Ortak veritabanı"). Demo için basit, paylaşılan bir token: kullanıcı ya da rol yok. Başlık yoksa ya da değer farklıysa, uç nokta var olsun olmasın 401:

```json
{"status":401,"error":"Unauthorized","code":"ADMIN_TOKEN_INVALID","message":"Missing or invalid X-Admin-Token"}
```

Uç noktalar salt okunurdur; hiçbir satırı değiştirmez. Kimlikler (`account`, `actor`) tam UUID döner; panel listede ilk 8 karakteri gösterir.

### `GET /admin/sessions`

Oturumlar (eski NeuralBank oturumları dahil), en yeni önce. Tüm parametreler isteğe bağlı:

| Parametre | Değer | Anlamı |
|---|---|---|
| `genuine` | `true` \| `false` | gerçek kullanıcı (account = actor) ya da saldırgan |
| `mode` | `COLLECTION` \| `DEMO` | |
| `action` | `ALLOW` \| `STEP_UP` \| `BLOCK` | son kararın eşiklerden gelen aksiyonu (`finalAction`); kararı olmayan oturumlar bu filtreyle hiç dönmez |
| `source` | `REAL` \| `SYNTHETIC` | gerçek katılımcıların ya da simüle katılımcıların oturumları (`synthetic`); verilmezse hepsi |
| `limit` | 1–200, varsayılan 50 | |
| `before` | ISO-8601 zaman | yalnızca bundan önce başlamış oturumlar (sayfalama) |

```json
// 200
{
  "items":[
    {"bankSessionId":"c3d…","account":"9b1e…","actor":"5f0…","genuine":false,"mode":"COLLECTION",
     "status":"COMPLETED","transferStatus":null,"stepUpPassed":false,
     "startedAt":"2026-12-19T10:02:11Z","endedAt":"2026-12-19T10:05:40Z",
     "finalRisk":900,"finalAction":"BLOCK","rulesFired":["BOT_TYPING","PASTE_IN_TEST","PASTE_PASSWORD"],
     "synthetic":false,"inputDevice":"mouse","screenWidth":1440,"screenHeight":900,"devicePixelRatio":2.0,
     "stroopSkipped":false}
  ],
  "nextBefore":"2026-12-16T10:02:11Z"
}
```

- `finalRisk`, `finalAction`: açılış sırasına göre (`task_session.started_at`) son kararı olan segmentin birikimli riski ve eşiklerin verdiği aksiyon. COLLECTION oturumunda da eşiklerin kararıdır (uygulanmamıştır). Karar yoksa ikisi de `null`.
- `rulesFired`: oturumun tüm segmentlerinde tetiklenen kurallar, tekrarsız ve alfabetik. Eski oturumlarda `PASTE_IBAN` görünebilir.
- `transferStatus`: yalnızca eski NeuralBank oturumlarında dolu; yeni oturumlarda `null`.
- `synthetic`: hesap sahibi ya da klavyedeki kişi simüle katılımcı (`participant.synthetic`). Panel bu oturumlarda "Sentetik" rozeti gösterir.
- `stroopSkipped`: katılımcı onay ekranında renk görme güçlüğü bildirdi, oturumda Stroop yok (V13; eski oturumlarda `false`). Panel "Stroop atlandı" rozeti ve detayda "Stroop: Atlandı" gösterir.
- `nextBefore`: sayfa dolduysa son satırın `startedAt`'i (sonraki sayfa için `before`); dolmadıysa `null`.

| Durum | code | Ne zaman |
|---|---|---|
| 400 | `VALIDATION` | `limit` 1–200 dışında, geçersiz `mode`/`action`/`genuine`/`source`/`before` |
| 401 | `ADMIN_TOKEN_INVALID` | |

### `GET /admin/sessions/{bankSessionId}`

Oturum (listedeki satırla aynı alanlar) ve segmentleri, açılış sırasıyla. Eski oturumlarda `DASHBOARD` ve `TRANSFER` segmentleri de görünür; panel bunları "(eski)" diye etiketler.

```json
// 200
{
  "session":{"bankSessionId":"c3d…","account":"9b1e…","actor":"5f0…","genuine":false,"finalRisk":900, "…":"…"},
  "segments":[
    {"sessionId":"a10…","segment":"LOGIN","status":"PROCESSED","startedAt":"…","submittedAt":"…","eventCount":42,
     "profileStatus":"SCORED","behaviorScore":4.25,"segmentRisk":708,"rulePoints":350,"riskScore":598,
     "action":"STEP_UP","rulesFired":["PASTE_PASSWORD"],
     "reasons":[{"kind":"FEATURE","segments":["LOGIN"],"feature":"pwd_flightMeanMs","label":"Şifre yazma ritmi",
                 "contribution":4.7,"value":212,"profileMean":118,"text":"…"}],
     "config":{"verificationThreshold":3.0,"risk":{"stepUpAt":500,"blockAt":800,"…":"…"}},
     "summary":[]},
    {"sessionId":"b20…","segment":"PARAGRAPH","…":"…",
     "summary":[{"label":"Yakın tuş geçişi (ort.)","value":142.4,"unit":"ms"},
                {"label":"Orta uzaklık geçişi (ort.)","value":171.0,"unit":"ms"},
                {"label":"Uzak tuş geçişi (ort.)","value":203.6,"unit":"ms"},
                {"label":"Uzak / yakın oranı","value":1.43,"unit":""},
                {"label":"Hata oranı","value":0.6,"unit":"%"}]}
  ]
}
```

- `behaviorScore`: segmentin Scaled Manhattan davranış skoru (ENROLLING'de `null`). `segmentRisk`: onun 0–1000 karşılığı. `rulePoints`: segmentin toplama eklediği kural puanı. `riskScore`: bu segmentten sonraki birikimli toplam risk. `action`: eşiklerin kararı. `reasons`: `risk_assessment.reasons` (biçim `GET …/risk` ile aynı). `config`: kararda kullanılan ayarlar.
- Kararı olmayan segment (açık, yarım kalmış ya da işlenememiş) yine listelenir; risk alanları `null`, `reasons` boş, `rulesFired` boş.
- `eventCount`: segmentin `interaction_event` satır sayısı.
- `summary`: segmentin vektöründen birkaç okunur değer (`AdminMetric`). Yalnızca PARAGRAPH'ta dolu: yakın / orta / uzak tuş geçişinin ortalaması (ms), uzak/yakın oranı, hata oranı (100 karakterde, `unit: "%"`). Diğer segmentlerde ve vektörü olmayan segmentte boş liste.

| Durum | code | Ne zaman |
|---|---|---|
| 400 | `VALIDATION` | id UUID değil |
| 401 | `ADMIN_TOKEN_INVALID` | |
| 404 | `BANK_SESSION_NOT_FOUND` | |

### `GET /admin/risk-config`

Etkin ayarlar, salt okunur; `risk_assessment.config` ile aynı biçim:

```json
// 200
{"verificationThreshold":3.0,
 "risk":{"stepUpAt":500,"blockAt":800,"monotonic":true,"weights":{"LOGIN":0.4,"PARAGRAPH":0.6},
         "rules":{"pastePassword":{"points":350},"pasteInTest":{"points":150},
                  "botTyping":{"points":400,"minFlights":8,"maxMeanMs":25.0,"maxCv":0.08},
                  "passwordHesitation":{"points":150,"minMs":5000}},
         "reasons":{"topFeatures":3,"minContribution":2.0}}}
```

`weights`: LOGIN ve bataryadaki her test için bir pozitif ağırlık, toplamları 1 (uygulama açılışta denetler); bataryada olmayan segmentin değeri ancak 0 olabilir. Eski kararların `config`'inde eski biçim (`{"login":…,"dashboard":…,"transfer":…}`, `pasteIban`) kalır.

## Herkese açık

Tanıtım sitesinin (`/`) istatistik paneli için. Kimlik doğrulaması yok; analist anahtarı gerekmez.

### `GET /public/stats`

Yalnızca **toplu ve anonim** sayılar. Hesap ID, actor ID, katılımcı kodu, oturum ID, ham olay ya da tek bir kişiye ait değer **dönmez**. Yanıt `Cache-Control: max-age=60, public` ile gelir.

```json
// 200
{"dataSource":"synthetic",
 "generatedAt":"2026-12-19T16:00:00Z",
 "minGroupSize":5,
 "enoughData":true,
 "totals":{"participants":40,"sessions":312,"assessedSessions":298},
 "thresholds":{"stepUpAt":500,"blockAt":800,"verificationThreshold":3.0},
 "riskHistogram":{"binWidth":100,"binCount":10,"max":1000},
 "groups":[
   {"group":"GENUINE","suppressed":false,"people":30,"sessions":220,
    "decisions":{"allow":188,"stepUp":22,"block":10},
    "riskHistogram":[42,56,44,30,20,12,8,4,3,1]},
   {"group":"ATTACKER","suppressed":true,"people":null,"sessions":null,"decisions":null,"riskHistogram":null}],
 "segments":[
   {"segment":"LOGIN","groups":[
     {"group":"GENUINE","suppressed":false,"people":30,"assessments":150,"meanBehaviorScore":1.62,"meanSegmentRisk":270},
     {"group":"ATTACKER","suppressed":true,"people":null,"assessments":null,"meanBehaviorScore":null,"meanSegmentRisk":null}]}]}
```

- **Yalnızca `COLLECTION` oturumları** sayılır; `DEMO` oturumları (sunum, deneme) hiçbir sayıya, gruba ya da `dataSource` hesabına girmez.
- **Kişi** = `bank_session.actor_id` (oturumu fiilen yapan katılımcı). **Grup**: `GENUINE` hesabın sahibinin kendi oturumları (`account_id = actor_id`), `ATTACKER` başkasının hesabına giriş denemeleri.
- **Karar ve risk**: oturumun son değerlendirmesi (admin listesiyle aynı kural: son segment). `groups[].sessions` yalnızca değerlendirmesi olan oturumları sayar; `decisions` ve `riskHistogram` (`binWidth` genişliğinde `binCount` kutu, son kutu `max`'ı da içerir) bunların dağılımıdır.
- **Segmentler**: profil karşılaştırması yapılmış değerlendirmeler (`behavior_score` boş değil); segment ve grup başına ortalama Scaled Manhattan skoru (2 basamak) ve segment riski (tam sayı).
- **5 kişi kuralı**: `minGroupSize` (5) kişiden azından oluşan her grup ya da segment-grup `suppressed: true` döner ve tüm sayıları `null` olur. Toplam kişi sayısı 5'in altındaysa `enoughData: false`, `totals: null`, iki grup da gizli, `segments: []`.
- **`dataSource`**: oturumun hesap sahibi ya da yapanı `participant.synthetic = true` ise oturum sentetik sayılır (V8 göçü, varsayılan `false`). Hiç sentetik oturum yoksa `real`, hepsi sentetikse `synthetic`, karışıksa `mixed`; oturum yoksa `real`. Site `synthetic` ve `mixed` için kapatılamayan bir uyarı gösterir. Sentetik katılımcılar `analysis/synthetic/generate.py` ile üretilir (bkz. `POST /auth/register`).

## Kaldırılanlar ve kalanlar

Kaldırıldı: `GET /tasks`, `GET /tasks/next`, `GET /tasks/code-entry`, `GET /tasks/{id}`, `POST /sessions/start`, `POST /sessions/submit`, `POST /sessions/{id}/abandon`; banka senaryosuyla birlikte (2026-12-19) `POST /bank-sessions/{id}/transfer` ve `GET /bank/instructions` (ikisi de artık 404).

Kalıyor:

- `POST /logs/sync`: aynı istek; V13'te iki ekleme. (1) Olaylarda isteğe bağlı `code` (en çok 32 karakter): tuş olaylarında `KeyboardEvent.code` (ör. `"Digit7"`, `"Numpad7"`), `interaction_event.key_code`'a yazılır. Arayüz bunu yalnızca hassas olmayan alanlarda gönderir (şifre ve kullanıcı adında fiziksel tuş şifreyi ele verirdi). (2) İstek başına en çok 5000 olay (önce 500): tarayıcı yine 500'lük parçalar gönderir, sentetik üreteç bir segmenti tek istekte gönderir.
- `GET /sessions/{id}/verification`: segment bazında ham doğrulama sonucu.
