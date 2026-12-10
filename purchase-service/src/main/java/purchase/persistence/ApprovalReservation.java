package purchase.persistence;

import purchase.domain.Purchase;

import java.util.UUID;

public record ApprovalReservation(Purchase purchase, UUID operationId, boolean alreadyApproved) {
    public static ApprovalReservation alreadyApproved(Purchase purchase) {
        return new ApprovalReservation(purchase, null, true);
    }
}
