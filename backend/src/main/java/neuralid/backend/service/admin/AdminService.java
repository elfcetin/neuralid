package neuralid.backend.service.admin;

import neuralid.backend.service.bank.BankError;
import neuralid.backend.service.bank.BankException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class AdminService {

    private final AdminSessionRepository repository;

    public AdminService(AdminSessionRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<AdminSessionSummary> sessions(AdminSessionFilter filter) {
        return repository.find(filter);
    }

    @Transactional(readOnly = true)
    public AdminSessionDetail session(UUID bankSessionId) {
        AdminSessionSummary session = repository.findById(bankSessionId)
                .orElseThrow(() -> new BankException(BankError.BANK_SESSION_NOT_FOUND,
                        "Bank session not found: " + bankSessionId));
        return new AdminSessionDetail(session, repository.findSegments(bankSessionId));
    }
}
