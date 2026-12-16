package neuralid.backend.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import neuralid.backend.service.bank.BankError;
import neuralid.backend.service.bank.BankException;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

// /admin uç noktaları: X-Admin-Token yoksa ya da yanlışsa 401 ADMIN_TOKEN_INVALID (GlobalExceptionHandler)
public class AdminTokenInterceptor implements HandlerInterceptor {

    public static final String HEADER = "X-Admin-Token";

    private final byte[] expected;

    public AdminTokenInterceptor(String token) {
        this.expected = token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String given = request.getHeader(HEADER);
        // Sabit süreli karşılaştırma
        if (given == null || !MessageDigest.isEqual(expected, given.getBytes(StandardCharsets.UTF_8))) {
            throw new BankException(BankError.ADMIN_TOKEN_INVALID, "Missing or invalid " + HEADER);
        }
        return true;
    }
}
