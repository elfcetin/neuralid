package neuralid.backend.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * algo-v2 koruması: veritabanı adresi Neon'u (neon.tech) gösteriyorsa ve
 * {@code NEURALID_ALLOW_SHARED_DB_MIGRATION=true} açıkça verilmemişse uygulama açılmaz. Bu dalın migration'ları
 * (V14, risk_assessment.critical) ortak veritabanına yanlışlıkla uygulanırsa, eski kodla çalışan canlı sunucunun
 * (Render) Flyway doğrulaması bilinmeyen sürüm yüzünden açılmayabilir.
 *
 * <p>BeanFactoryPostProcessor: hiçbir bean (veri kaynağı, Flyway) oluşturulmadan önce çalışır.
 */
@Component
public class SharedDatabaseMigrationGuard implements BeanFactoryPostProcessor, EnvironmentAware {

    public static final String ALLOW_PROPERTY = "neuralid.allow-shared-db-migration";
    public static final String ALLOW_ENV = "NEURALID_ALLOW_SHARED_DB_MIGRATION";

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        check(environment.getProperty("spring.datasource.url"), environment.getProperty(ALLOW_PROPERTY));
    }

    /** Neon adresi + izin yok → IllegalStateException; başka her durumda sessiz. */
    public static void check(String url, String allow) {
        boolean neon = url != null && url.toLowerCase(Locale.ROOT).contains("neon.tech");
        if (neon && !"true".equalsIgnoreCase(allow == null ? "" : allow.trim())) {
            throw new IllegalStateException("""
                    Veritabanı adresi Neon'u (neon.tech) gösteriyor; feature/algo-v2 backend'i ortak veritabanına \
                    bağlı açılmaz. Bu dalın migration'ı (V14) Neon'a uygulanırsa canlı sunucu (Render) Flyway \
                    doğrulamasında açılmayabilir. Yerel veritabanı için DB_URL'i jdbc:postgresql://localhost:5432/<db> \
                    yapın. Bilerek ortak veritabanına uygulamak için %s=true verin.""".formatted(ALLOW_ENV));
        }
    }
}
