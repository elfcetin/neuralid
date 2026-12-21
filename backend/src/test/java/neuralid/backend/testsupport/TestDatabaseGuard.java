package neuralid.backend.testsupport;

import neuralid.backend.config.DatabaseLocation;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * Her Spring test bağlamı açılmadan önce (META-INF/spring.factories) veritabanı adresini denetler: testler
 * yalnızca yerel Docker'daki test veritabanına ({@code neuralid.test.database}, varsayılan neuralid_test)
 * bağlanabilir. Adres neon.tech içeriyorsa, yerel değilse ya da başka bir veritabanını gösteriyorsa bağlam
 * hata verir ve test durur: ortak veritabanına test verisi yazılmaz, Flyway clean çalışmaz.
 *
 * <p>Denetim geçerse test veritabanı yoksa oluşturulur (bir kez). Yerel sunucuya ulaşılamazsa bir şey
 * yapılmaz; veritabanı isteyen testler kendi bağlantı hatasıyla düşer.
 */
public class TestDatabaseGuard implements ContextCustomizerFactory {

    static final String DATABASE_PROPERTY = "neuralid.test.database";
    private static volatile boolean ensured;

    @Override
    public ContextCustomizer createContextCustomizer(Class<?> testClass, List<ContextConfigurationAttributes> attrs) {
        return new Customizer();
    }

    /** Testlerin bağlanacağı adres kabul edilebilir mi; değilse nedenini anlatan IllegalStateException. */
    static DatabaseLocation check(String url, String testDatabase) {
        if (url == null) {
            throw new IllegalStateException("Testlerde spring.datasource.url tanımlı değil");
        }
        if (url.toLowerCase().contains("neon.tech")) {
            throw new IllegalStateException("TESTLER DURDURULDU: veritabanı adresi ORTAK veritabanını (neon.tech) "
                    + "gösteriyor. Testler yalnızca yerel Docker'daki test veritabanında çalışır.");
        }
        DatabaseLocation location;
        try {
            location = DatabaseLocation.parse(url);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("TESTLER DURDURULDU: veritabanı adresi çözümlenemedi", e);
        }
        if (!location.isLocal()) {
            throw new IllegalStateException("TESTLER DURDURULDU: veritabanı yerel değil (" + location.host()
                    + "). Testler yalnızca yerel Docker'daki test veritabanında çalışır.");
        }
        if (testDatabase == null || !testDatabase.equals(location.database())) {
            throw new IllegalStateException("TESTLER DURDURULDU: testler " + location.database()
                    + " veritabanına bağlanacaktı; yalnızca test veritabanı (" + testDatabase + ") kullanılabilir.");
        }
        return location;
    }

    private static final class Customizer implements ContextCustomizer {

        @Override
        public void customizeContext(ConfigurableApplicationContext context, MergedContextConfiguration config) {
            ConfigurableEnvironment env = context.getEnvironment();
            DatabaseLocation location = check(env.getProperty("spring.datasource.url"),
                    env.getProperty(DATABASE_PROPERTY));
            ensureDatabase(location, env.getProperty("spring.datasource.username"),
                    env.getProperty("spring.datasource.password"));
        }

        // Aynı sınıftan bağlamlar önbellek anahtarında eşit sayılsın (tek durumsuz denetim)
        @Override
        public boolean equals(Object other) {
            return other instanceof Customizer;
        }

        @Override
        public int hashCode() {
            return Customizer.class.hashCode();
        }
    }

    private static synchronized void ensureDatabase(DatabaseLocation location, String user, String password) {
        if (ensured) {
            return;
        }
        String admin = "jdbc:postgresql://" + location.host() + ":" + location.port() + "/postgres";
        try (Connection c = DriverManager.getConnection(admin, user, password);
             PreparedStatement exists = c.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?")) {
            exists.setString(1, location.database());
            try (ResultSet rs = exists.executeQuery()) {
                if (!rs.next()) {
                    if (!location.database().matches("[a-z0-9_]+")) {
                        throw new IllegalStateException("Geçersiz test veritabanı adı: " + location.database());
                    }
                    try (Statement create = c.createStatement()) {
                        create.execute("CREATE DATABASE " + location.database());
                    }
                }
            }
            ensured = true;
        } catch (SQLException e) {
            // Yerel sunucu kapalı ya da yetki yok: veritabanı isteyen testler kendi hatasıyla düşer
        }
    }
}
