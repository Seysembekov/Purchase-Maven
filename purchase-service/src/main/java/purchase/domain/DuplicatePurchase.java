package purchase.domain;

public class DuplicatePurchase extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public DuplicatePurchase(String businessKey, Throwable cause) {
        super("Purchase already exists: " + businessKey, cause);
    }
}