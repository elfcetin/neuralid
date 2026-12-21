package neuralid.backend.config;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * Bir JDBC PostgreSQL adresinin nereyi gösterdiği: yerel (bu makinedeki Docker) mı, ortak (ör. Neon) mı.
 * Açılış uyarısı ({@link DatabaseStartupCheck}) ve testlerin veritabanı korumasında kullanılır.
 *
 * <p>Yalnızca adres çözümlenir; kullanıcı adı ve şifre burada yoktur, günlüğe de yazılmaz.
 */
public record DatabaseLocation(String host, int port, String database) {

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "::1", "[::1]");
    private static final String PREFIX = "jdbc:postgresql://";

    /** jdbc:postgresql://host[:port]/db[?…]; başka biçimde IllegalArgumentException. */
    public static DatabaseLocation parse(String jdbcUrl) {
        if (jdbcUrl == null || !jdbcUrl.startsWith(PREFIX)) {
            throw new IllegalArgumentException("not a jdbc:postgresql:// URL");
        }
        URI uri = URI.create("postgresql://" + jdbcUrl.substring(PREFIX.length()));
        if (uri.getHost() == null) {
            throw new IllegalArgumentException("JDBC URL has no host");
        }
        String path = uri.getPath() == null ? "" : uri.getPath();
        String database = path.startsWith("/") ? path.substring(1) : path;
        return new DatabaseLocation(uri.getHost().toLowerCase(Locale.ROOT), uri.getPort() < 0 ? 5432 : uri.getPort(),
                database);
    }

    public boolean isLocal() {
        return LOCAL_HOSTS.contains(host);
    }

    // Neon ve benzeri bulut adresleri; testlerin asla bağlanmaması gerekenler
    public boolean isNeon() {
        return host.endsWith("neon.tech");
    }

    @Override
    public String toString() {
        return host + ":" + port + "/" + database;
    }
}
