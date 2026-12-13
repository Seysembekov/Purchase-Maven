package budget.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record BudgetCheckRequest(
        @NotBlank String purchaseId,
        @NotBlank String businessKey,
        @NotNull @Positive BigDecimal amount
) {
}
