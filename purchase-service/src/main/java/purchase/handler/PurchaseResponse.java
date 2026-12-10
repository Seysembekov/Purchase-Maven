package purchase.handler;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Purchase information returned by the API")
public record PurchaseResponse(
        String id,
        String businessKey,
        @Schema(example = "DRAFT") String status,
        String title,
        int quantity,
        @Schema(description = "Price per unit in KZT") BigDecimal price,
        String createdBy,
        boolean managerApproved,
        boolean stockAvailable,
        boolean deliveryConfirmed
) {
}
