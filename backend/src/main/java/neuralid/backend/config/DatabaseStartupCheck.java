package neuralid.backend.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Açılışta hangi veritabanına bağlanıldığını yazar (adres; kullanıcı ve şifre değil). Ortak veritabanına
 * bağlıyken admin token'ı hâlâ herkesin bildiği varsayılansa uyarır: o token'la admin paneli ve sentetik
 * kayıt ortak veriye açılır (docs/PLAN.md, "Ortak veritabanı"). Yayında (NEURALID_STRICT_STARTUP=true,
 * render.yaml) bu durumda uygulama hiç açılmaz.
 */
@Component
public class DatabaseStartupCheck {

    public static final String DEFAULT_ADMIN_TOKEN = "neuralbank-demo-admin";
    private static final Logger log = LoggerFactory.getLogger(DatabaseStartupCheck.class);

    private final boolean shared;
    private final boolean defaultToken;

    public DatabaseStartupCheck(String url, String adminToken) {
        this(url, adminToken, false);
    }

    @Autowired
    public DatabaseStartupCheck(@Value("${spring.datasource.url}") String url,
                                @Value("${neuralbank.admin.token}") String adminToken,
                                @Value("${neuralid.strict-startup:false}") boolean strict) {
        DatabaseLocation location = DatabaseLocation.parse(url);
        this.shared = !location.isLocal();
        this.defaultToken = DEFAULT_ADMIN_TOKEN.equals(adminToken);
        if (shared) {
            log.info("Veritabanı: ORTAK ({})", location);
        } else {
            log.info("Veritabanı: yerel ({})", location);
        }
        if (unsafe() && strict) {
            throw new IllegalStateException("Ortak veritabanına varsayılan admin token ile açılmaz: "
                    + "NEURALBANK_ADMIN_TOKEN'a uzun rastgele bir değer verin");
        }
        if (unsafe()) {
            log.warn("""

                    *** UYARI: ORTAK veritabanına bağlısınız ama admin token varsayılan değerde ("{}"). ***
                    *** Bu değeri bilen herkes admin paneline ve sentetik kayda erişir.                    ***
                    *** .env'e NEURALBANK_ADMIN_TOKEN=<uzun rastgele değer> yazıp backend'i yeniden başlatın. ***""",
                    DEFAULT_ADMIN_TOKEN);
        }
    }

    // Ortak veritabanı + varsayılan admin token
    public boolean unsafe() {
        return shared && defaultToken;
    }
}
