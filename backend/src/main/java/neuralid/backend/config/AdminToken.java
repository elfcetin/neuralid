package neuralid.backend.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

// Analist anahtarı (neuralbank.admin.token). /admin uç noktaları ve sentetik katılımcı kaydı ister.
// Bean AdminWebConfig'te: web katmanı dilim testlerinde (@WebMvcTest) de yüklensin.
public class AdminToken {

    public static final String HEADER = "X-Admin-Token";

    private final byte[] expected;

    public AdminToken(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("neuralbank.admin.token must not be blank");
        }
        this.expected = token.getBytes(StandardCharsets.UTF_8);
    }

    // Sabit süreli karşılaştırma; null false
    public boolean matches(String given) {
        return given != null && MessageDigest.isEqual(expected, given.getBytes(StandardCharsets.UTF_8));
    }
}
