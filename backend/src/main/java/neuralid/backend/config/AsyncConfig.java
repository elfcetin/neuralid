package neuralid.backend.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

// @Async'i açar. Spring Boot'un otomatik kurduğu "applicationTaskExecutor" havuzu kullanılır;
// boyutu spring.task.execution.pool.* ile ayarlanabilir.
@Configuration
@EnableAsync
public class AsyncConfig {
}
