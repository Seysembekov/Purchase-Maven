package purchase.handler;

import java.time.OffsetDateTime;

public record PurchaseHistoryResponse(
        String previousStatus,
        String newStatus,
        String changedBy,
        OffsetDateTime changedAt,
        String changeReason,
        String correlationId
) {
}
