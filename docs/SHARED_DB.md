# Ortak veritabanı

Ekip aynı veritabanını kullanır: pilot ve veri toplama verisi tek yerde birikir. Yerel veritabanı (Docker) kalır;
testler ve deneme amaçlı her şey orada.

## Kurulum (bir kez, bir kişi)

1. Yönetilen bir PostgreSQL açın (ör. Neon ya da Supabase), **Avrupa bölgesi** (tuş vuruşu verisi kişisel veridir).
   PostgreSQL 16 ya da 17.
2. Uygulama için bir kullanıcı ve veritabanı oluşturun. Bağlantı adresini JDBC biçiminde yazın:
   `jdbc:postgresql://<host>/<veritabanı>?sslmode=require`
3. Bilgileri ekibe **özelden** iletin (şifre WhatsApp grubuna, repoya ya da ekran görüntüsüne girmesin).
4. Mevcut veri taşınacaksa (ör. bir kişinin yerelindeki gerçek katılımcılar), **tek bir kaynaktan** ve uygulama
   ortak veritabanına hiç bağlanmadan önce:
   ```bash
   docker exec neuralid-db pg_dump -U neuralid -d neuralid --no-owner --no-privileges > yedek.sql
   psql "<postgres://… adresi>" -v ON_ERROR_STOP=1 -f yedek.sql
   ```
   Döküm `flyway_schema_history`'yi de taşır; uygulama sonra yalnızca eksik migration'ları uygular.
   Taşıma yapılmayacaksa ilk açılışta Flyway şemayı V1'den kurar.

## Herkes (bir kez)

`.env`'ye (repo kökünde, git'e girmez) ekleyin:

```
SHARED_DB_URL=jdbc:postgresql://<host>/<veritabanı>?sslmode=require
SHARED_DB_USER=...
SHARED_DB_PASSWORD=...
```

## Çalıştırma

```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=shared   # ortak veritabanı
./mvnw spring-boot:run                                      # yerel veritabanı (varsayılan)
./mvnw test                                                 # her zaman yerel
```

## Kurallar

- **Testler ortak veritabanında çalışmaz.** `./mvnw test` profili açmaz; entegrasyon testleri yerel veritabanında
  kendi şemalarını kurup siler. `-Dspring.profiles.active=shared` ile test çalıştırmayın.
- **Ortak veritabanına bağlanmadan önce `git pull`.** Uygulama açılışta Flyway migration'larını uygular. Kimin
  çalıştırdığı fark etmez; ama:
  - Birleştirilmemiş (PR'daki) bir daldan ortak veritabanına bağlanmayın: o dalın migration'ı (ör. V9) ortak
    şemaya girer, sonra başka bir V9 gelirse uygulama kimsede açılmaz.
  - Yeni migration'ı olan değişiklik önce ana dala birleşir, sonra ortak veritabanında çalıştırılır.
  - Daha eski kodla açmak çalışır (Flyway ileri migration'ları yok sayar), ama şema farklı olabilir; güncel kodla
    çalışın.
- **Sentetik veri** ortak veritabanında üretilebilir; gerçek veriden `participant.synthetic` ile ayrılır
  (docs/PLAN.md "Sentetik veri"). Yine de veri toplama başladıktan sonra yalnızca gerekirse.
- **Yedek:** veri toplama başlamadan önce sağlayıcının otomatik yedeğini açın; önemli adımlardan önce `pg_dump`.

## Henüz yerel kalanlar

`analysis/export.sh` ve `analysis/synthetic/clear.py` Docker'daki yerel veritabanına (`neuralid-db` container'ı)
bağlanır. Ortak veritabanından dışa aktarma ya da sentetik veri silme için bunlara ayrıca bağlantı seçeneği
eklenmeli.
