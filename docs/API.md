# NeuralBank API

Durum: kimlik, bank oturumu, segment, `transfer`, `end` ve talimat uç noktaları uygulandı (3. adım). Risk motoru (6. adım), step-up ve `GET …/risk` (7. adım) ve `/admin` analist uç noktaları (8. adım) da uygulandı. Plan ve gerekçeler: [PLAN.md](PLAN.md).

## Genel kurallar

- Tüm uç noktalar `/api/v1` altında.
- Hatalar mevcut `ApiErrorResponse` biçiminde döner. Biçime bir `code` alanı ekleniyor; eski istemciyi bozmaz:

  ```json
  {"status":409,"error":"Conflict","code":"SEGMENT_OUT_OF_ORDER","message":"..."}
  ```

  NeuralBank hatalarında ve istek biçimi hatalarında (`VALIDATION`) `code` her zaman vardır; diğer hatalarda (ör. `/logs/sync` 404/409) alan hiç yazılmaz.

- Mevcut `POST /logs/sync` isteği **değişmiyor** (alan adı `sessionID` olarak kalıyor). Yeni uç noktalarda alan adları `sessionId` biçiminde.
- Form içerikleri sunucuya hiç gitmez: IBAN, tutar, alıcı ve açıklama tarayıcıda kalır. Sunucu yalnızca olayları ve "DONE" bilgisini alır.
- Kullanıcı adı, şifre, alıcı, IBAN ve tutar alanlarında tuşun kendisi değil, yalnızca kategorisi kaydedilir. Tek istisna transfer açıklaması: katılımcı talimat kartındaki sabit, kurgusal metni yazar ve bu alanda ham tuş kaydedilir.
- **Modlar:** `DEMO` modunda kararlar uygulanır ve risk bilgisi döner. `COLLECTION` modunda kararlar yalnızca kaydedilir: `action` her zaman `ALLOW`, `risk` her zaman `null`, transfer her zaman `COMPLETED`; SMS uç noktaları kullanılmaz.

## Olay tipleri (eklemeler)

| Tip | value | Ne zaman |
|---|---|---|
| `FOCUS` | alan id'si: `username`, `password`, `recipient`, `iban`, `amount`, `description` | input odak alınca. Odak alan olmayan bir elemana (ör. düğme) geçince olay yok |
| `FOCUS` | `page` | katılımcı başka sekmeden ya da pencereden geri dönünce (`tabSwitchCount`). Fare hareketi gibi, `PAUSE` üretmez ve duraksama sayacını sıfırlamaz |
| `PASTE` | `"<alan>:<karakter sayısı>"`, ör. `"iban:26"` | `paste` olayı (içerik kaydedilmez) |

`KEYSTROKE` ve `KEY_UP` olaylarının value alanı, `data-nid-sensitive` işaretli alanlarda kategori olur (`LETTER`, `DIGIT`, …). Bu, mevcut CODE_ENTRY kuralının aynısı. Açıklama alanı dışındaki tüm form alanları bu işareti taşır.

- `KEY_UP` değerini tuşun **basıldığı** alan belirler: tutar alanında basılıp açıklamada bırakılan tuş kategori olarak gider.
- Yalnızca form alanlarındaki basışlar kaydedilir. Düğmede basılan Enter tuş olayı üretmez (oluşan tıklama `MOUSE_CLICK` olarak görünür).

## Kimlik

### `POST /auth/register`

İlk girişte hesap oluşturur. Yalnızca hesabın sahibi kaydolabilir: `actorCode` ile `username` aynı olmalı. İki kod da karşılaştırılmadan önce kırpılıp büyük harfe çevrilir (`" p07 "` → `P07`); cevaptaki `username` bu hâlidir.

```json
// istek
{"username":"P07","password":"demo-sifre-1","actorCode":"P07","consentGiven":true}
// 201
{"participantId":"9b1e…","username":"P07"}
```

| Durum | code | Ne zaman |
|---|---|---|
| 400 | `VALIDATION` | şifre 10–64 karakter değil, en az bir harf (Türkçe harfler dahil) ve bir rakam içermiyor ya da UTF-8 olarak 72 bayttan uzun (BCrypt sınırı; Türkçe harfler 2 bayt); ya da kod deseni (`^[A-Z0-9-]{2,20}$`) tutmuyor. Arayüz aynı kuralı gönderimden önce uygular ve şifre alanında "En az 10 karakter, harf ve rakam içersin" yazar. Kural yalnızca kayıtta; daha önce kısa şifreyle açılmış hesaplar giriş yapabilir |
| 400 | `CONSENT_REQUIRED` | `consentGiven` true değil |
| 403 | `ACTOR_MISMATCH` | `actorCode` ≠ `username` |
| 409 | `USERNAME_TAKEN` | hesap zaten var |

### `POST /auth/login`

Şifreyi doğrular, bir bank oturumu ve onun LOGIN segmentini açar.

```json
// istek
{"username":"P07","password":"demo-sifre-1","actorCode":"P12","consentGiven":true,"mode":"COLLECTION"}
// 201
{"bankSessionId":"c3d…","loginSegment":{"sessionId":"a10…","segment":"LOGIN","startedAt":"2026-12-16T10:02:11Z"}}
```

| Durum | code | Ne zaman |
|---|---|---|
| 400 | `CONSENT_REQUIRED` | `consentGiven` true değil; önce bu kontrol edilir ve hiçbir satır yazılmaz |
| 401 | `INVALID_CREDENTIALS` | kullanıcı yok ya da şifre yanlış; ikisi için aynı mesaj |
| 400 | `VALIDATION` | eksik alan, geçersiz `actorCode` ya da `mode` |
| 429 | `TOO_MANY_ATTEMPTS` | isteğe bağlı, uygulanmadı: aynı kullanıcı adıyla 5 dakikada 10 hatalı deneme |

Akışın ayrıntıları:

- `consentGiven`, klavyedeki kişinin (`actorCode`) onay ekranında verdiği açık onaydır ve `participant.consent_given` alanına yazılır. `participant` satırı yoksa oluşturulur (saldırgan rolündeki kişinin hesabı olmayabilir), varsa onay güncellenir. `/auth/register` de aynısını yapar.
- Login sayfasındaki olaylar istemcide `EventBuffer`'da birikir. Başarılı girişten sonra, gönderme anına kadar olanlar `loginSegment.sessionId` ile `/logs/sync`'e gönderilir, ardından segment `complete` edilir. 401 gelirse tampon ve iki alan da temizlenir: deneme baştan yazılır, yoksa kullanıcı adı alanı boş kalıp profili bozardı. Tampon `PAUSE` üretmez.
- Sunucu `participantId = UUIDv5(username, NEURALID_NAMESPACE)` değerini kendisi hesaplar; kullanıcı adının düz hâli saklanmaz. Java'daki karşılığı `participantId.test.js` içindeki sabit örnekle test edilir.

## Bank oturumu ve segmentler

### `POST /bank-sessions/{bankSessionId}/segments`

```json
// istek
{"segment":"DASHBOARD"}
// 201
{"sessionId":"d20…","segment":"DASHBOARD","startedAt":"…"}
```

| Durum | code | Ne zaman |
|---|---|---|
| 404 | `BANK_SESSION_NOT_FOUND` | |
| 409 | `BANK_SESSION_CLOSED` | oturum ACTIVE değil |
| 409 | `SEGMENT_OUT_OF_ORDER` | sıra LOGIN → DASHBOARD → TRANSFER ve her segment bir kez |
| 400 | `VALIDATION` | `DASHBOARD` ya da `TRANSFER` değil (LOGIN'i `/auth/login` açar) |

### `POST /bank-sessions/{bankSessionId}/segments/{sessionId}/complete`

Segmenti kapatır. Özellik çıkarma, doğrulama ve risk hesabı **bu istek içinde, sırayla** yapılır; arka planda iş kalmaz. Üç segment için de çalışır; TRANSFER bununla kapatılırsa transfer kararı da uygulanır (`/transfer` aynı işi yapar, cevabında ayrıca `transferStatus` döner; arayüz onu kullanır).

`profileStatus`: `ENROLLING` (profil henüz yok ya da bu segment profile girdi) | `SCORED` | `UNSCORED` (doğrulama yapılamadı; `enrolledCount` 0). Profile yalnızca hesap sahibinin COLLECTION oturumları girer; saldırgan ve demo oturumları `enrolledCount`'u artırmaz.

```json
// 200, DEMO modu
{
  "segment":"LOGIN","profileStatus":"SCORED","enrolledCount":5,"requiredSessions":5,
  "action":"BLOCK",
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
- `reasons`: önce bu segmentin en çok sapan özellikleri, sonra oturumda o ana kadar tetiklenen kurallar. Kural başına tek neden vardır ve bir kez puan verir; `segments` tetiklendiği segmentlerdir, metinde de yazar.
- Toplam risk oturum içinde düşmez (`neuralbank.risk.monotonic`, varsayılan `true`): `score = max(önceki toplam risk, bu segmentten sonra hesaplanan)`. Önceki değer korunduysa `reasons` bir `PEAK` nedeniyle başlar; `segments` en yüksek değere ilk ulaşılan segment, `riskScore` o değerdir. Ardından o segmentin özellik nedenleri, sonra bu segmentinkiler ve kurallar gelir:

  ```json
  {"kind":"PEAK","segments":["LOGIN"],"riskScore":916,
   "text":"En yüksek risk Giriş segmentinde: 916 korunuyor (bu segmentten sonra hesaplanan 784)"}
  ```
- `action` transferden önce de `BLOCK` olabilir; durdurulacak transfer olmadığı için arayüz bunu SMS doğrulaması olarak uygular. SMS geçildiyse yeniden istenmez: `STEP_UP` (ve transferden önce `BLOCK`) yerine `ALLOW` döner. Transferde `BLOCK` her durumda uygulanır.
- Risk hesaplanamadıysa akış kesilmez: `action` `ALLOW`, `risk` `null`.

```json
// 200, COLLECTION modu: karar yalnızca kaydedilir; action hep ALLOW, risk hep null
{"segment":"LOGIN","profileStatus":"ENROLLING","enrolledCount":1,"requiredSessions":5,"action":"ALLOW","risk":null}
```

| Durum | code | Ne zaman |
|---|---|---|
| 404 | `BANK_SESSION_NOT_FOUND` / `SEGMENT_NOT_FOUND` | |
| 409 | `SEGMENT_NOT_ACTIVE` | segment zaten kapalı; istemci tekrar gönderimde bunu başarı sayabilir (mevcut submit davranışı gibi) |
| 500 | `EXTRACTION_FAILED` | segment FAILED olur; istemci ALLOW gibi devam eder, sonraki segment açılabilir |

### `POST /bank-sessions/{bankSessionId}/transfer`

TRANSFER segmentini kapatır ve transfer kararını verir.

```json
// istek
{"sessionId":"e30…"}
// 200
{"transferStatus":"COMPLETED","action":"ALLOW","risk":null}
```

`transferStatus`: `COMPLETED` | `PENDING_STEP_UP` | `BLOCKED`. `PENDING_STEP_UP`'ta oturum açık kalır, `BLOCKED`'da oturum da `BLOCKED` olur. İkisi yalnızca DEMO modunda; COLLECTION modunda her zaman `COMPLETED`. `risk` yalnızca DEMO modunda dolu.

| Durum | code |
|---|---|
| 404 | `BANK_SESSION_NOT_FOUND` / `SEGMENT_NOT_FOUND` |
| 400 | `VALIDATION` (`sessionId` yok) |
| 409 | `SEGMENT_OUT_OF_ORDER` (segment TRANSFER değil; açık kalır) |
| 409 | `SEGMENT_NOT_ACTIVE` |
| 409 | `BANK_SESSION_CLOSED` (tamamlanmış transferin tekrarı da bunu alır) |
| 500 | `EXTRACTION_FAILED` (transfer yine `COMPLETED` olur) |

### `POST /bank-sessions/{bankSessionId}/step-up`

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
{"verified":true,"transferStatus":"COMPLETED"}
```

Bekleyen transfer varsa bu istekle tamamlanır; transfer henüz gönderilmediyse `transferStatus` `null`.

| Durum | code | Ne zaman |
|---|---|---|
| 422 | `WRONG_CODE` | gövdede `attemptsLeft` |
| 410 | `CHALLENGE_EXPIRED` | süresi dolmuş, yenisiyle değiştirilmiş ya da kullanılmış kod; deneme hakkından düşmez |
| 429 | `TOO_MANY_ATTEMPTS` | 3. hatada (`neuralbank.step-up.max-attempts`); oturum ve bekleyen transfer `BLOCKED` olur. Hatalar oturum boyunca sayılır, yeni kod hakkı yenilemez |
| 400 | `VALIDATION` | `challengeId` yok ya da kod 6 rakam değil |
| 404 | `BANK_SESSION_NOT_FOUND` / `CHALLENGE_NOT_FOUND` | |
| 409 | `BANK_SESSION_CLOSED` | oturum ACTIVE değil (`/step-up` için de) |

### `POST /bank-sessions/{bankSessionId}/end`

Çıkış ya da sekme kapanışı. Açık segmentler ve ACTIVE oturum ABANDONED olur; COMPLETED ya da BLOCKED oturum değişmez. Cevap 204; tekrar çağrı da 204 döner. Oturum yoksa 404 `BANK_SESSION_NOT_FOUND`.

### `GET /bank-sessions/{bankSessionId}/risk`

Demo göstergesi ve karar paneli. Arayüz her segment sonunda ve SMS doğrulamasından sonra okur. COLLECTION oturumunda 404 `BANK_SESSION_NOT_FOUND`.

```json
// 200
{
  "score":500,"segmentScore":null,"action":"STEP_UP",
  "reasons":[{"kind":"RULE","segments":["LOGIN"],"rule":"PASTE_PASSWORD","points":350,"text":"Giriş: Şifre yazılmadı, yapıştırıldı"}],
  "stepUpPassed":false,"transferStatus":"PENDING_STEP_UP","stepUpAt":500,"blockAt":800,
  "segments":[
    {"segment":"LOGIN","profileStatus":"ENROLLING","behaviorScore":null,"segmentRisk":null,
     "rulePoints":350,"riskScore":350,"action":"ALLOW"}
  ]
}
```

`score`, `segmentScore` ve `reasons` son kapanan segmentindir; henüz karar yoksa `score` ve `action` `null`. Üstteki `action` uygulanan aksiyondur (SMS geçildiyse `ALLOW`, oturum durdurulduysa `BLOCK`); `segments[].action` eşiklerin verdiği karardır.

## Talimat metni

### `GET /bank/instructions`

Transfer açıklama alanına yazılacak sabit metin. Tek kaynağı backend'deki `TransferFeatureExtractor.DESCRIPTION_TEXT`; `desc_*` özellikleri aynı metinden türetilir. Arayüz, transfer sayfasını açmadan önce buradan okur.

```json
// 200
{"transfer":{"description":"Aralık ayı kira payı, teşekkürler"}}
```

## Analist

Arayüz: `/admin` (aynı frontend, ayrı sayfa). Tüm `/admin` uç noktaları `X-Admin-Token` başlığı ister. Değer `application.properties`'teki `neuralbank.admin.token` (varsayılan `neuralbank-demo-admin`; `.env`'de `NEURALBANK_ADMIN_TOKEN` ile değiştirilebilir). Demo için basit, paylaşılan bir token: kullanıcı ya da rol yok. Başlık yoksa ya da değer farklıysa, uç nokta var olsun olmasın 401:

```json
{"status":401,"error":"Unauthorized","code":"ADMIN_TOKEN_INVALID","message":"Missing or invalid X-Admin-Token"}
```

Uç noktalar salt okunurdur; hiçbir satırı değiştirmez. Kimlikler (`account`, `actor`) tam UUID döner; panel listede ilk 8 karakteri gösterir.

### `GET /admin/sessions`

Bank oturumları, en yeni önce. Tüm parametreler isteğe bağlı:

| Parametre | Değer | Anlamı |
|---|---|---|
| `genuine` | `true` \| `false` | gerçek kullanıcı (account = actor) ya da saldırgan |
| `mode` | `COLLECTION` \| `DEMO` | |
| `action` | `ALLOW` \| `STEP_UP` \| `BLOCK` | son kararın eşiklerden gelen aksiyonu (`finalAction`); kararı olmayan oturumlar bu filtreyle hiç dönmez |
| `limit` | 1–200, varsayılan 50 | |
| `before` | ISO-8601 zaman | yalnızca bundan önce başlamış oturumlar (sayfalama) |

```json
// 200
{
  "items":[
    {"bankSessionId":"c3d…","account":"9b1e…","actor":"5f0…","genuine":false,"mode":"COLLECTION",
     "status":"COMPLETED","transferStatus":"COMPLETED","stepUpPassed":false,
     "startedAt":"2026-12-16T10:02:11Z","endedAt":"2026-12-16T10:05:40Z",
     "finalRisk":900,"finalAction":"BLOCK","rulesFired":["BOT_TYPING","PASTE_IBAN","PASTE_PASSWORD"]}
  ],
  "nextBefore":"2026-12-16T10:02:11Z"
}
```

- `finalRisk`, `finalAction`: segment sırasına göre (LOGIN → DASHBOARD → TRANSFER) son kararı olan segmentin birikimli riski ve eşiklerin verdiği aksiyon. COLLECTION oturumunda da eşiklerin kararıdır (uygulanmamıştır). Karar yoksa ikisi de `null`.
- `rulesFired`: oturumun tüm segmentlerinde tetiklenen kurallar, tekrarsız ve alfabetik.
- `nextBefore`: sayfa dolduysa son satırın `startedAt`'i (sonraki sayfa için `before`); dolmadıysa `null`.

| Durum | code | Ne zaman |
|---|---|---|
| 400 | `VALIDATION` | `limit` 1–200 dışında, geçersiz `mode`/`action`/`genuine`/`before` |
| 401 | `ADMIN_TOKEN_INVALID` | |

### `GET /admin/sessions/{bankSessionId}`

Oturum (listedeki satırla aynı alanlar) ve segmentleri, sırayla:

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
     "config":{"verificationThreshold":3.0,"risk":{"stepUpAt":500,"blockAt":800,"…":"…"}}}
  ]
}
```

- `behaviorScore`: segmentin Scaled Manhattan davranış skoru (ENROLLING'de `null`). `segmentRisk`: onun 0–1000 karşılığı. `rulePoints`: segmentin toplama eklediği kural puanı. `riskScore`: bu segmentten sonraki birikimli toplam risk. `action`: eşiklerin kararı. `reasons`: `risk_assessment.reasons` (biçim `GET …/risk` ile aynı). `config`: kararda kullanılan ayarlar.
- Kararı olmayan segment (açık, yarım kalmış ya da işlenememiş) yine listelenir; risk alanları `null`, `reasons` boş, `rulesFired` boş.
- `eventCount`: segmentin `interaction_event` satır sayısı.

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
 "risk":{"stepUpAt":500,"blockAt":800,"monotonic":true,"weights":{"login":0.35,"dashboard":0.15,"transfer":0.5},
         "rules":{"pastePassword":{"points":350},"pasteIban":{"points":150},
                  "botTyping":{"points":400,"minFlights":8,"maxMeanMs":25.0,"maxCv":0.08},
                  "passwordHesitation":{"points":150,"minMs":5000}},
         "reasons":{"topFeatures":3,"minContribution":2.0}}}
```

## Kaldırılanlar ve kalanlar

Kaldırıldı: `GET /tasks`, `GET /tasks/next`, `GET /tasks/code-entry`, `GET /tasks/{id}`, `POST /sessions/start`, `POST /sessions/submit`, `POST /sessions/{id}/abandon`.

Kalıyor:

- `POST /logs/sync`: değişmeden.
- `GET /sessions/{id}/verification`: segment bazında ham doğrulama sonucu.
