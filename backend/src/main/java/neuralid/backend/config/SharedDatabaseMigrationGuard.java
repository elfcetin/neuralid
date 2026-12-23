package neuralid.backend.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Ortak veritabanı koruması (algo-v2): veritabanı Neon'daysa (adres neon.tech içeriyorsa), Flyway'de
 * uygulanmamış (pending) migration varsa ve {@code NEURALID_ALLOW_SHARED_DB_MIGRATION=true} açıkça verilmemişse
 * uygulama açılmaz; migration çalıştırılmaz. Migration'lar zaten uygulanmışsa (bekleyen yoksa) normal açılır.
 *
 * <p>Sebep: bir dalın migration'ı ortak veritabanına (ör. yerelden, .env Neon'u gösterirken) yanlışlıkla
 * uygulanırsa canlıdaki eski kod çalışırken ortak şema ve veri değişir; geri almak yedek ister. (Eski kod açılmaya
 * devam eder: Flyway, kodun bilmediği "gelecek" migration'ları varsayılan olarak yok sayar. Ama ör. V14 yeni etkin
 * görevler ekledi ve eski kod görevi dile bakmadan seçer.) Yayına alırken Render'da değişken {@code true}
 * verilir (render.yaml, docs/PLAN.md "algo-v2 yayın adımları").
 *
 * <p>BeanPostProcessor: {@link Flyway} bean'i oluşturulunca, Spring Boot'un Flyway başlatıcısı {@code migrate}'i
 * (ya da bir {@code FlywayMigrationStrategy}'yi) çağırmadan önce çalışır. Yalnızca okur ({@code flyway.info()},
 * flyway_schema_history); engel varsa uygulama açılmaz ve hiçbir migration çalışmaz.
 */
@Component
public class SharedDatabaseMigrationGuard implements BeanPostProcessor, EnvironmentAware {

    private static final Logger log = LoggerFactory.getLogger(SharedDatabaseMigrationGuard.class);

    public static final String ALLOW_PROPERTY = "neuralid.allow-shared-db-migration";
    public static final String ALLOW_ENV = "NEURALID_ALLOW_SHARED_DB_MIGRATION";

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof Flyway flyway) {
            guard(flyway, environment);
        }
        return bean;
    }

    static void guard(Flyway flyway, Environment environment) {
        String url = databaseUrl(flyway, environment.getProperty("spring.datasource.url"));
        if (!isShared(url)) {
            return;
        }
        List<String> pending = pending(flyway);
        check(url, environment.getProperty(ALLOW_PROPERTY), pending);
        if (!pending.isEmpty()) {
            log.warn("Ortak veritabanına {} migration uygulanacak ({}=true): {}", pending.size(), ALLOW_ENV,
                    String.join(", ", pending));
        }
    }

    /**
     * Neon + bekleyen migration + izin yok → IllegalStateException; başka her durumda sessiz.
     *
     * @param pending uygulanmamış migration'lar (ör. "V15__critical_assessment"); boşsa engel yok
     */
    public static void check(String url, String allow, List<String> pending) {
        if (isShared(url) && !pending.isEmpty() && !"true".equalsIgnoreCase(allow == null ? "" : allow.trim())) {
            throw new IllegalStateException("""
                    Veritabanı Neon'da (neon.tech) ve uygulanmamış migration var: %s. Ortak veritabanına migration \
                    uygulamak canlıdaki kod çalışırken ortak şemayı ve veriyi değiştirir; migration çalıştırılmadı, \
                    uygulama açılmıyor. Yerel veritabanı için DB_URL'i \
                    jdbc:postgresql://localhost:5432/<db> yapın. Bilerek uygulamak için (yayına alma, \
                    docs/PLAN.md) %s=true verin.""".formatted(String.join(", ", pending), ALLOW_ENV));
        }
    }

    static boolean isShared(String url) {
        return url != null && url.toLowerCase(Locale.ROOT).contains("neon.tech");
    }

    static List<String> pending(Flyway flyway) {
        MigrationInfo[] pending = flyway.info().pending();
        return Arrays.stream(pending == null ? new MigrationInfo[0] : pending)
                .map(m -> (m.getVersion() == null ? "R" : "V" + m.getVersion()) + "__"
                        + m.getDescription().replace(' ', '_'))
                .toList();
    }

    // Flyway'in kullandığı bağlantının gerçek adresi; okunamazsa yapılandırmadaki adres
    static String databaseUrl(Flyway flyway, String configured) {
        DataSource dataSource = flyway.getConfiguration().getDataSource();
        if (dataSource != null) {
            try (Connection c = dataSource.getConnection()) {
                String url = c.getMetaData().getURL();
                if (url != null) {
                    return isShared(configured) ? configured : url;
                }
            } catch (SQLException e) {
                log.debug("Veritabanı adresi bağlantıdan okunamadı", e);
            }
        }
        return configured;
    }
}
