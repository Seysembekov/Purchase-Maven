package purchase.security;

import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.util.UUID;

public final class CorrelationIds {
    private CorrelationIds() {
    }

    public static String clean(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 64
                || raw.chars().anyMatch(Character::isWhitespace)) {
            return UUID.randomUUID().toString();
        }
        return raw;
    }

    public static String current() {
        String id = MDC.get("correlationId");
        return id == null || id.isBlank() ? "missing" : id;
    }

    public static void echo(HttpServletResponse response, String value) {
        response.setHeader("X-Correlation-Id", value);
    }
}
