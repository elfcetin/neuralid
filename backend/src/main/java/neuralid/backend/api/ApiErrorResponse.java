package neuralid.backend.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

// Tüm hata cevaplarının ortak gövdesi: {status, error, code, message}. code: docs/API.md'deki makine
// kodu; kodu olmayan hatalarda alan hiç yazılmaz. attemptsLeft yalnızca WRONG_CODE'da yazılır.
public record ApiErrorResponse(int status, String error,
                               @JsonInclude(JsonInclude.Include.NON_NULL) String code,
                               String message,
                               @JsonInclude(JsonInclude.Include.NON_NULL) Integer attemptsLeft) {

    public static ApiErrorResponse of(HttpStatusCode statusCode, String code, String message) {
        return of(statusCode, code, message, null);
    }

    public static ApiErrorResponse of(HttpStatusCode statusCode, String code, String message, Integer attemptsLeft) {
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        String error = status != null ? status.getReasonPhrase() : String.valueOf(statusCode.value());
        return new ApiErrorResponse(statusCode.value(), error, code, message, attemptsLeft);
    }
}
