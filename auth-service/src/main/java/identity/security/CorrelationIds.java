package identity.security;

import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.util.UUID;
import java.util.regex.Pattern;

public final class CorrelationIds {
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._:-]{1,64}");

    private CorrelationIds() { }

    public static String clean(String raw) {
        return raw == null || !SAFE_ID.matcher(raw).matches() ? UUID.randomUUID().toString() : raw;
    }

    public static String current() {
        String value = MDC.get("correlationId");
        return value == null || value.isBlank() ? "missing" : value;
    }

    public static void echo(HttpServletResponse response, String value) {
        response.setHeader("X-Correlation-Id", value);
    }
}
