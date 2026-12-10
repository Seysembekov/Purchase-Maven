package purchase.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorrelationIdsTest {
    @Test
    void keepsSimpleSafeId() {
        assertEquals("request-123:abc", CorrelationIds.clean("request-123:abc"));
    }

    @Test
    void replacesHeaderInjectionAndOversizedValues() {
        String newline = CorrelationIds.clean("good\r\nX-Injected: true");
        String oversized = CorrelationIds.clean("x".repeat(65));
        assertNotEquals("good\r\nX-Injected: true", newline);
        assertNotEquals("x".repeat(65), oversized);
        assertTrue(newline.length() <= 64);
        assertTrue(oversized.length() <= 64);
    }
}
