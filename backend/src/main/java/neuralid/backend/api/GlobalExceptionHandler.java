package neuralid.backend.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import neuralid.backend.api.web.SpaFallback;
import neuralid.backend.service.SessionNotActiveException;
import neuralid.backend.service.SessionNotFoundException;
import neuralid.backend.service.TaskNotFoundException;
import neuralid.backend.service.bank.BankError;
import neuralid.backend.service.bank.BankException;
import neuralid.backend.service.verification.VerificationNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String VALIDATION = BankError.VALIDATION.name();

    // NeuralBank hataları: durum ve code docs/API.md'deki gibi
    @ExceptionHandler(BankException.class)
    public ResponseEntity<ApiErrorResponse> handleBank(BankException ex) {
        HttpStatusCode status = HttpStatusCode.valueOf(ex.getError().status());
        return ResponseEntity.status(status).body(
                ApiErrorResponse.of(status, ex.getError().name(), ex.getMessage(), ex.getAttemptsLeft()));
    }

    // 404: görev, oturum veya doğrulama kaydı yok
    @ExceptionHandler({TaskNotFoundException.class, SessionNotFoundException.class,
            VerificationNotFoundException.class})
    public ResponseEntity<ApiErrorResponse> handleNotFound(RuntimeException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    // 409: /logs/sync kapanmış segmente olay gönderdi
    @ExceptionHandler(SessionNotActiveException.class)
    public ResponseEntity<ApiErrorResponse> handleNotActive(SessionNotActiveException ex) {
        return build(HttpStatus.CONFLICT, ex.getMessage());
    }

    // 400: @Valid @RequestBody hataları
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleBodyValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::describe)
                .collect(Collectors.joining("; "));
        if (message.isEmpty()) {
            message = "Validation failed";
        }
        return build(HttpStatus.BAD_REQUEST, VALIDATION, message);
    }

    // 400: metot parametresi doğrulama hataları (@PathVariable / @RequestParam üzerindeki kısıtlar)
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodValidation(HandlerMethodValidationException ex) {
        String message = ex.getAllErrors().stream()
                .map(error -> error.getDefaultMessage() != null ? error.getDefaultMessage() : error.toString())
                .collect(Collectors.joining("; "));
        return build(HttpStatus.BAD_REQUEST, VALIDATION, message.isEmpty() ? "Validation failed" : message);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException ex) {
        String message = ex.getConstraintViolations().stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.joining("; "));
        return build(HttpStatus.BAD_REQUEST, VALIDATION, message.isEmpty() ? "Validation failed" : message);
    }

    // 400: bozuk JSON, geçersiz UUID/enum gövdede
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return build(HttpStatus.BAD_REQUEST, VALIDATION, "Malformed request body");
    }

    // 400: path'te geçersiz UUID vb.
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return build(HttpStatus.BAD_REQUEST, VALIDATION, "Invalid value for parameter '" + ex.getName() + "'");
    }

    // 404, eşleşen route ya da dosya yok. Sayfa isteğiyse (yayında frontend aynı sunucuda) index.html 404 ile
    // döner ve frontend "Sayfa bulunamadı" gösterir; API ve dosya istekleri JSON 404 alır (SpaFallback).
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<?> handleNoResource(NoResourceFoundException ex, HttpServletRequest request) {
        Resource index = new ClassPathResource("static/index.html");
        if (SpaFallback.wantsPage(request.getMethod(), request.getRequestURI()) && index.exists()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).contentType(MediaType.TEXT_HTML).body(index);
        }
        return build(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    // Geri kalanlar: Spring'in kendi HTTP hataları (404 route yok, 405, 415...) kendi
    // status'larıyla, beklenmeyen her şey 500 olarak, yine aynı formatta döner.
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleOther(Exception ex) {
        if (ex instanceof ErrorResponse errorResponse) {
            HttpStatusCode status = errorResponse.getStatusCode();
            String detail = errorResponse.getBody().getDetail();
            return build(status, detail != null ? detail : ex.getMessage());
        }
        log.error("Unhandled exception", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error");
    }

    private static String describe(FieldError error) {
        return error.getField() + ": " + error.getDefaultMessage();
    }

    private static ResponseEntity<ApiErrorResponse> build(HttpStatusCode status, String message) {
        return build(status, null, message);
    }

    private static ResponseEntity<ApiErrorResponse> build(HttpStatusCode status, String code, String message) {
        return ResponseEntity.status(status).body(ApiErrorResponse.of(status, code, message));
    }
}
