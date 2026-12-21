package neuralid.backend.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import neuralid.backend.service.bank.BankError;
import neuralid.backend.service.bank.BankException;
import org.springframework.web.servlet.HandlerInterceptor;

// /admin uç noktaları: X-Admin-Token yoksa ya da yanlışsa 401 ADMIN_TOKEN_INVALID (GlobalExceptionHandler)
public class AdminTokenInterceptor implements HandlerInterceptor {

    public static final String HEADER = AdminToken.HEADER;

    private final AdminToken token;

    public AdminTokenInterceptor(AdminToken token) {
        this.token = token;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!token.matches(request.getHeader(HEADER))) {
            throw new BankException(BankError.ADMIN_TOKEN_INVALID, "Missing or invalid " + HEADER);
        }
        return true;
    }
}
