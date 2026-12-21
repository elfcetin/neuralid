package neuralid.backend.service.bank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Simüle SMS doğrulaması.
 *
 * @param enabled     false (varsayılan): uç noktalar STEP_UP_DISABLED döner, istemci SMS ekranına gitmez.
 *                    Kod silinmedi; batarya için sonra yeniden açılabilir.
 * @param codeTtl     kodun geçerlilik süresi
 * @param maxAttempts bank oturumu boyunca toplam hatalı deneme; ulaşılınca oturum durdurulur
 */
@ConfigurationProperties("neuralbank.step-up")
public record StepUpProperties(@DefaultValue("false") boolean enabled, @DefaultValue("3m") Duration codeTtl,
                               @DefaultValue("3") int maxAttempts) {

    public StepUpProperties {
        if (!codeTtl.isPositive() || maxAttempts < 1) {
            throw new IllegalArgumentException("neuralbank.step-up: code-ttl and max-attempts must be positive");
        }
    }
}
