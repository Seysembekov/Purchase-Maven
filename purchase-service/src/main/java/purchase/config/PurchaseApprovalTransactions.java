
package purchase.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import purchase.domain.ApprovalInProgress;
import purchase.domain.Purchase;
import purchase.domain.PurchaseId;
import purchase.domain.rule.PurchaseRule;
import purchase.domain.rule.PurchasePolicy;
import purchase.domain.status.Approved;
import purchase.domain.status.PurchaseStatus;
import purchase.persistence.ApprovalReservation;
import purchase.persistence.PurchaseJpa;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
public class PurchaseApprovalTransactions {

    private final PurchaseJpa db;
    private final PurchaseRule rules;
    private final PurchasePolicy policy;
    private final Duration reservationTtl;

    public PurchaseApprovalTransactions(
            PurchaseJpa db,
            @Qualifier("purchaseRule") PurchaseRule rules,
            PurchasePolicy policy,
            @Value("${app.approval.reservation-ttl:30s}") Duration reservationTtl,
            @Value("${app.downstream.timeout:2s}") Duration budgetTimeout
    ) {
        if (reservationTtl == null || reservationTtl.isNegative() || reservationTtl.isZero()) {
            throw new IllegalArgumentException(
                    "app.approval.reservation-ttl must be positive"
            );
        }

        if (budgetTimeout == null || budgetTimeout.isNegative() || budgetTimeout.isZero()
                || reservationTtl.compareTo(budgetTimeout.multipliedBy(2)) <= 0) {
            throw new IllegalArgumentException(
                    "app.approval.reservation-ttl must be greater than twice app.downstream.timeout"
            );
        }

        this.db = db;
        this.rules = rules;
        this.policy = policy;
        this.reservationTtl = reservationTtl;
    }

    @Transactional
    public ApprovalReservation reserve(PurchaseId id) {
        OffsetDateTime staleBefore =
                OffsetDateTime.now(ZoneOffset.UTC).minus(reservationTtl);

        ApprovalReservation reservation = db.reserveApproval(id, staleBefore);

        if (!reservation.alreadyApproved()) {
            policy.check(reservation.purchase(), new Approved());
        }

        return reservation;
    }

    @Transactional
    public Purchase complete(
            PurchaseId id,
            UUID operationId,
            String actor,
            String correlationId
    ) {
        Purchase purchase = db.findByIdForUpdate(id)
                .orElseThrow(() -> new purchase.domain.PurchaseNotFound(id));

        if (purchase.getStatus() instanceof Approved) {
            return purchase;
        }

        if (!db.isApprovalReservationActive(id, operationId)) {
            throw new ApprovalInProgress();
        }

        PurchaseStatus previous = purchase.getStatus();

        purchase.markManagerApproved();
        rules.check(purchase, new Approved());

        db.clearApprovalReservation(id, operationId);

        purchase.changeStatus(new Approved());

        db.update(purchase);

        db.recordStatusChange(
                id,
                previous,
                purchase.getStatus(),
                actor,
                "Manager approved after successful budget check",
                correlationId
        );

        return purchase;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void release(PurchaseId id, UUID operationId) {

        db.findByIdForUpdate(id)
                .ifPresent(ignored -> db.clearApprovalReservation(id, operationId));
    }
}
