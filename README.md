# NeuralID

Klavye ve fare kullanma ritminden kimlik doğrulama araştırması. TED Üniversitesi bilgisayar mühendisliği bitirme projesi.

Katılımcı bir hesapla giriş yapar ve kısa testleri tamamlar: paragraf yazma, kod girişi, hedef tıklama, slider, çizgi takibi, Stroop. Sistem tuşların basılı tutulma süresini, tuşlar arası geçişleri ve fare hareketlerini ölçer. İlk 5 oturumdan kişinin davranış profilini çıkarır, sonraki oturumları bu profille karşılaştırıp bir risk skoru üretir: şifre doğru olsa bile klavyedeki kişi hesabın sahibi mi?

**Yayında:** https://neuralid.onrender.com · katılım: [/test](https://neuralid.onrender.com/test) · demo: [/test?demo=1](https://neuralid.onrender.com/test?demo=1)

**Ekip:** Zümra Gönder, Elif Çetin, Onur Kaya, İlhan Yusuf Güneş

## Yapı

| Klasör | İçerik |
| --- | --- |
| `backend/` | Spring Boot (Java 21) API, Flyway migration'ları, özellik çıkarımı, profil karşılaştırma ve risk motoru |
| `frontend/` | React + Vite: tanıtım sitesi (`/`), katılımcı uygulaması (`/test`), analist paneli (`/admin`) |
| `analysis/` | Python: sentetik veri üreteci, değerlendirme ve dışa aktarma araçları |
| `docs/` | `PLAN.md` (yol haritası, testlerin tasarımı, yayına alma), `API.md` |

## Yerelde çalıştırma

```
cp .env.example .env              # değerleri doldurun
docker compose up -d              # yerel PostgreSQL
cd backend && ./mvnw spring-boot:run
cd frontend && npm install && npm run dev   # http://localhost:5173
```

Ortak veritabanı (Neon) ve ayrıntılar için `docs/PLAN.md` dosyasındaki "Ortak veritabanı" bölümüne bakın.

## Testler

```
cd backend && ./mvnw test         # yerel Docker veritabanı açık olmalı
cd frontend && npm test && npm run lint
cd analysis && python -m pytest
```

## Yayına alma

Tek servis: kökteki `Dockerfile` frontend'i derleyip backend'in içine koyar; Render bu imajı `render.yaml` ile çalıştırır. Kurulum, ortam değişkenleri, yedekleme ve siteyi uyanık tutan iş akışı (`.github/workflows/keepalive.yml`) `docs/PLAN.md` dosyasındaki "Yayına alma" bölümünde.
