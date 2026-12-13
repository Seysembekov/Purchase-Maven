package purchase.client;

import java.math.BigDecimal;

public record BudgetCheckRequest(
        String purchaseId,
        String businessKey,
        BigDecimal amount,
        String correlationId
) {
}
