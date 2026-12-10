package purchase.domain;

import java.time.OffsetDateTime;

public record PurchaseStatusChange(
        String previousStatus,
        String newStatus,
        String changedBy,
        OffsetDateTime changedAt,
        String changeReason,
        String correlationId
) {
}
