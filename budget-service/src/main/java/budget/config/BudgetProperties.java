package budget.config;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;

@Validated
@ConfigurationProperties(prefix = "app.budget")
public record BudgetProperties(
        @NotNull
        @DecimalMin(value = "0.00", inclusive = false)
        BigDecimal maxAmount
) {
}
