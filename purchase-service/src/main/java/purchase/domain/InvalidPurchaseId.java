
package purchase.domain;

public class InvalidPurchaseId extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public InvalidPurchaseId() {
        super("id must be a UUID");
    }
}
