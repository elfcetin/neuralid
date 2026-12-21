package neuralid.backend.api.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Barındırma platformunun sağlık denetimi (render.yaml healthCheckPath). Veritabanına dokunmaz: sık
 * yoklama Neon'un uykuya geçmesini engellemesin (ücretsiz planda işlem saati sınırlı).
 */
@RestController
public class HealthController {

    @GetMapping("/api/health")
    public Map<String, String> health() {
        return Map.of("status", "ok");
    }
}
