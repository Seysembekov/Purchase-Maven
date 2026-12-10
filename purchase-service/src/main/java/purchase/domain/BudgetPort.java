package purchase.domain;

public interface BudgetPort {
    void checkBudget(Purchase purchase, String idempotencyKey);
}
