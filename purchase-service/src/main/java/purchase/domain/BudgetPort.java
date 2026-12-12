package purchase.domain;

public interface BudgetPort {

    void check(Purchase purchase);

    void checkBudget(Purchase purchase, String idempotencyKey);
}