package purchase.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.UUID;

public final class CorrelationIds {
    private CorrelationIds() {
    }

    public static String get(HttpServletRequest request) {
        Object existing = request.getAttribute("correlationId");
        if (existing instanceof String value && !value.isBlank()) {
            return value;
        }
        String value = request.getHeader("X-Correlation-Id");
        return value == null || value.isBlank() ? UUID.randomUUID().toString() : value;
    }

    public static void echo(HttpServletResponse response, String value) {
        response.setHeader("X-Correlation-Id", value);
    }
}
