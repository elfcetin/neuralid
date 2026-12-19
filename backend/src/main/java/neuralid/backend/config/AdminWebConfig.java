package neuralid.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// Analist paneli: /admin uç noktaları X-Admin-Token ister. Demo için basit, paylaşılan bir token
// (neuralbank.admin.token, application.properties). Aynı anahtar sentetik katılımcı kaydında da istenir.
@Configuration
public class AdminWebConfig implements WebMvcConfigurer {

    private final AdminToken token;

    public AdminWebConfig(@Value("${neuralbank.admin.token}") String token) {
        this.token = new AdminToken(token);
    }

    @Bean
    AdminToken adminToken() {
        return token;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AdminTokenInterceptor(token)).addPathPatterns("/api/v1/admin/**");
    }
}
