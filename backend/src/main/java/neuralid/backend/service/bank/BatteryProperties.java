package neuralid.backend.service.bank;

import neuralid.backend.db.TaskType;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Davranışsal test bataryası ({@code neuralbank.battery.*}).
 *
 * @param tests LOGIN'den sonra sırayla açılan testler; boş olabilir (oturum yalnızca LOGIN)
 */
@ConfigurationProperties("neuralbank.battery")
public record BatteryProperties(List<TaskType> tests) {

    public BatteryProperties {
        tests = tests == null ? List.of() : List.copyOf(tests);
    }
}
