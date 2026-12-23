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

	// Kuru çalıştırmada ve ortak veritabanı bayrağıyla reprocess migration UYGULAMAZ (Flyway kapalı): kuru çalıştırma
	// hiçbir şey yazmaz; ortak veritabanında migration'lar deploy ile uygulanır, bekleyen varsa reprocess durur.
	static boolean reprocessWithoutMigrations(String[] args) {
		List<String> list = List.of(args);
		return list.contains("--" + DRY_RUN + "=true") || list.contains("--" + ALLOW_SHARED + "=true");
	}

	static final String DRY_RUN = "neuralid.reprocess.dry-run";
	static final String ALLOW_SHARED = "neuralid.reprocess.allow-shared-database";

	private static int reprocess(String[] args) {
		var builder = new SpringApplicationBuilder(BackendApplication.class).web(WebApplicationType.NONE);
		if (reprocessWithoutMigrations(args)) {
			builder.properties("spring.flyway.enabled=false");
		}
		try (var context = builder.run(args)) {
			ReprocessService service = context.getBean(ReprocessService.class);
			if (List.of(args).contains("--" + DRY_RUN + "=true")) {
				System.out.println(service.dryRun().describe());
				return 0;
			}
			return service.run().failed() == 0 ? 0 : 1;
		}
	}

	private static int backfill(String[] args) {
		try (var context = new SpringApplicationBuilder(BackendApplication.class)
				.web(WebApplicationType.NONE).run(args)) {
			return context.getBean(RiskBackfillService.class).run().failed() == 0 ? 0 : 1;
		}
	}

}
