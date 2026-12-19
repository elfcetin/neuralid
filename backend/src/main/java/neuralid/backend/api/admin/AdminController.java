package neuralid.backend.api.admin;

import neuralid.backend.db.BankMode;
import neuralid.backend.service.admin.AdminService;
import neuralid.backend.service.admin.AdminSessionDetail;
import neuralid.backend.service.admin.AdminDataSource;
import neuralid.backend.service.admin.AdminSessionFilter;
import neuralid.backend.service.risk.RiskAction;
import neuralid.backend.service.risk.RiskConfig;
import neuralid.backend.service.risk.RiskService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.OffsetDateTime;
import java.util.UUID;

// Analist paneli; X-Admin-Token AdminTokenInterceptor'da kontrol edilir
@RestController
@Validated
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final AdminService adminService;
    private final RiskService riskService;

    public AdminController(AdminService adminService, RiskService riskService) {
        this.adminService = adminService;
        this.riskService = riskService;
    }

    @GetMapping("/sessions")
    public AdminSessionPage sessions(
            @RequestParam(required = false) BankMode mode,
            @RequestParam(required = false) Boolean genuine,
            @RequestParam(required = false) RiskAction action,
            @RequestParam(required = false) AdminDataSource source,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime before,
            @RequestParam(defaultValue = "" + AdminSessionFilter.DEFAULT_LIMIT)
            @Min(1) @Max(AdminSessionFilter.MAX_LIMIT) int limit) {
        var filter = new AdminSessionFilter(mode, genuine, action, source, before, limit);
        return AdminSessionPage.of(adminService.sessions(filter), limit);
    }

    @GetMapping("/sessions/{bankSessionId}")
    public AdminSessionDetail session(@PathVariable UUID bankSessionId) {
        return adminService.session(bankSessionId);
    }

    @GetMapping("/risk-config")
    public RiskConfig riskConfig() {
        return riskService.config();
    }
}
