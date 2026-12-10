package purchase;

import org.junit.jupiter.api.Test;
import purchase.domain.PurchaseId;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PurchaseIdTest {
    @Test
    void createsUuid() {
        PurchaseId id = PurchaseId.newId();
        assertEquals(UUID.fromString(id.value()).toString(), id.value());
    }

    @Test
    void acceptsValidUuid() {
        String value = UUID.randomUUID().toString();
        assertEquals(value, new PurchaseId(value).value());
    }

    @Test
    void rejectsNullBlankAndInvalidIds() {
        assertThrows(IllegalArgumentException.class, () -> new PurchaseId(null));
        assertThrows(IllegalArgumentException.class, () -> new PurchaseId(" "));
        assertThrows(IllegalArgumentException.class, () -> new PurchaseId("not-a-uuid"));
    }
}
