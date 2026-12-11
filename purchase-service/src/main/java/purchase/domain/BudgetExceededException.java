package purchase.domain;

import java.math.BigDecimal;

public class BudgetExceededException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final BigDecimal requestedAmount;
    private final BigDecimal maximumAmount;

    public BudgetExceededException(
            BigDecimal requestedAmount,
            BigDecimal maximumAmount
    ) {
        super(
                "Purchase total " + requestedAmount
                        + " exceeds the configured per-purchase budget limit "
                        + maximumAmount
        );

        this.requestedAmount = requestedAmount;
        this.maximumAmount = maximumAmount;
    }

    public BigDecimal getRequestedAmount() {
        return requestedAmount;
    }

    public BigDecimal getMaximumAmount() {
        return maximumAmount;
    }
}