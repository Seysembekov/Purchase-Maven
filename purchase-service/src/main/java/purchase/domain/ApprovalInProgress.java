package purchase.domain;

public class ApprovalInProgress extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ApprovalInProgress() {
        super("Approval is already being processed for this purchase");
    }
}
