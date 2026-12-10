
package purchase.domain;

public class PurchaseNotFound extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public PurchaseNotFound(PurchaseId id) {
        super("Purchase not found: " + id.value());
    }
}
