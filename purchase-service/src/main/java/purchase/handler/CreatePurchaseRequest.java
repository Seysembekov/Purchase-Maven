package purchase.handler;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Create a purchase request")
public record CreatePurchaseRequest(
        @NotBlank(message = "must not be blank")
        @Schema(description = "Unique business key", example = "PR-2026-001", requiredMode = Schema.RequiredMode.REQUIRED)
        String businessKey,

        @NotBlank(message = "must not be blank")
        @Size(max = 120)
        @Schema(description = "Product title", example = "Business laptop", maxLength = 120, requiredMode = Schema.RequiredMode.REQUIRED)
        String title,

        @NotNull
        @Min(1)
        @Schema(description = "Number of units", example = "2", minimum = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        Integer quantity,

        @NotNull
        @DecimalMin(value = "0.01")
        @Digits(integer = 10, fraction = 2)
        @Schema(description = "Price per unit in KZT", example = "250000.00", minimum = "0.01", requiredMode = Schema.RequiredMode.REQUIRED)
        BigDecimal price
) {
}
