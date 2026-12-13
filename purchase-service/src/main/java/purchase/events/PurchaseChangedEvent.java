package purchase.events;

import java.time.Instant;

public record PurchaseChangedEvent(
        String purchaseId,
        String businessKey,
        String status,
        String createdBy,
        String changedBy,
        Instant changedAt,
        String correlationId
) {
}
