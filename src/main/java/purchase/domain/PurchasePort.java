package purchase.domain;

import purchase.domain.status.PurchaseStatus;

/** Port for publishing the existing purchase status-change notification. */
public interface PurchasePort {
    void statusChanged(PurchaseId id, PurchaseStatus status);
}
