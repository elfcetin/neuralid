package neuralid.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

/**
 * CORS: varsayılan kapalı. Yayında frontend aynı adresten gelir (aynı origin, CORS gerekmez). Frontend ayrı
 * bir adreste barındırılırsa (VITE_API_BASE ile) o adres(ler) CORS_ALLOWED_ORIGINS'e virgülle yazılır, ör.
 * https://neuralid.example.com. Yalnızca /api/** açılır; çerez kullanılmadığından credentials kapalı.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final String[] origins;

    public CorsConfig(@Value("${neuralid.cors.allowed-origins:}") String origins) {
        this.origins = Arrays.stream(origins.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (origins.length == 0) return;
        registry.addMapping("/api/**")
                .allowedOrigins(origins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("Content-Type", AdminToken.HEADER)
                .maxAge(3600);
    }
}
