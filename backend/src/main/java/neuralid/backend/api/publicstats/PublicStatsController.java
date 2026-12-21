package neuralid.backend.api.publicstats;

import neuralid.backend.service.publicstats.PublicStats;
import neuralid.backend.service.publicstats.PublicStatsService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

// Tanıtım sitesi: kimlik doğrulama yok; yalnızca toplu ve anonim istatistikler (docs/API.md)
@RestController
@RequestMapping("/api/v1/public")
public class PublicStatsController {

    private final PublicStatsService service;

    public PublicStatsController(PublicStatsService service) {
        this.service = service;
    }

    @GetMapping("/stats")
    public ResponseEntity<PublicStats> stats() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic())
                .body(service.stats());
    }
}
