package neuralid.backend;

import neuralid.backend.service.analysis.ReprocessService;
import neuralid.backend.service.risk.RiskBackfillService;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.List;

@SpringBootApplication
@ConfigurationPropertiesScan
public class BackendApplication {

	// Komut: toplanmış oturumların riskini yeniden hesaplar ve çıkar (web sunucusu açılmaz)
	static final String BACKFILL_COMMAND = "backfill-risk";

	// Komut (yalnızca analiz, yerel kopya): bütün segmentleri ham olaylardan yeniden işler (ReprocessService)
	static final String REPROCESS_COMMAND = "reprocess";

	public static void main(String[] args) {
		if (List.of(args).contains(BACKFILL_COMMAND)) {
			System.exit(backfill(args));
		}
		if (List.of(args).contains(REPROCESS_COMMAND)) {
			System.exit(reprocess(args));
		}
		SpringApplication.run(BackendApplication.class, args);
	}

	private static int reprocess(String[] args) {
		try (var context = new SpringApplicationBuilder(BackendApplication.class)
				.web(WebApplicationType.NONE).run(args)) {
			return context.getBean(ReprocessService.class).run().failed() == 0 ? 0 : 1;
		}
	}

	private static int backfill(String[] args) {
		try (var context = new SpringApplicationBuilder(BackendApplication.class)
				.web(WebApplicationType.NONE).run(args)) {
			return context.getBean(RiskBackfillService.class).run().failed() == 0 ? 0 : 1;
		}
	}

}
