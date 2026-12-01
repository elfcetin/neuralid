package neuralid.backend.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

// Tüm hata cevaplarının ortak gövdesi: {status, error, message}
public record ApiErrorResponse(int status, String error, String message) {

    public static ApiErrorResponse of(HttpStatusCode statusCode, String message) {
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        String error = status != null ? status.getReasonPhrase() : String.valueOf(statusCode.value());
        return new ApiErrorResponse(statusCode.value(), error, message);
    }
}
