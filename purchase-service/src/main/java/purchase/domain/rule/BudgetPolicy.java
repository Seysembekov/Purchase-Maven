package purchase.domain.rule;

import purchase.domain.BudgetExceededException;
import purchase.domain.Purchase;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Checks the maximum allowed total amount of a single purchase.
 */
public final class BudgetPolicy {

    private final BigDecimal maximumAmount;

    public BudgetPolicy(BigDecimal maximumAmount) {

        this.maximumAmount = Objects.requireNonNull(
                maximumAmount,
                "maximumAmount is required"
        );

        if (maximumAmount.signum() <= 0) {
            throw new IllegalArgumentException(
                    "The maximum purchase budget must be greater than zero"
            );
        }
    }

    public void check(Purchase purchase) {

        Objects.requireNonNull(purchase, "purchase is required");

        if (purchase.getPrice() == null
                || purchase.getPrice().signum() < 0
                || purchase.getQuantity() <= 0) {

            throw new IllegalArgumentException(
                    "Purchase price and quantity must be valid before budget validation"
            );
        }

        BigDecimal totalAmount = purchase.getPrice()
                .multiply(BigDecimal.valueOf(purchase.getQuantity()));

        if (totalAmount.compareTo(maximumAmount) > 0) {

            throw new BudgetExceededException(
                    totalAmount,
                    maximumAmount
            );
        }
    }
}