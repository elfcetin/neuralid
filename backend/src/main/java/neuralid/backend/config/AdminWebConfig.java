package neuralid.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// Analist paneli: /admin uç noktaları X-Admin-Token ister. Demo için basit, paylaşılan bir token
// (neuralbank.admin.token, application.properties).
@Configuration
public class AdminWebConfig implements WebMvcConfigurer {

    private final String token;

    public AdminWebConfig(@Value("${neuralbank.admin.token}") String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("neuralbank.admin.token must not be blank");
        }
        this.token = token;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AdminTokenInterceptor(token)).addPathPatterns("/api/v1/admin/**");
    }
}
