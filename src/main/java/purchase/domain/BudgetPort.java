package purchase.domain;

/** Domain port for the required budget check before a purchase is approved. */
public interface BudgetPort {
    void checkBudget(Purchase purchase);
}
