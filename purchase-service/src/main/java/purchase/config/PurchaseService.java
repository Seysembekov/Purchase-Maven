package purchase.config;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import purchase.domain.BudgetPort;
import purchase.persistence.ApprovalReservation;
import purchase.security.CorrelationIds;
import java.util.UUID;
import purchase.domain.DownstreamRejected;
import purchase.domain.DownstreamUnavailable;
import purchase.domain.DuplicatePurchase;
import purchase.domain.Purchase;
import purchase.domain.PurchaseId;
import purchase.domain.PurchaseNotFound;
import purchase.domain.PurchaseStatusChange;
import purchase.domain.rule.PurchasePolicy;
import purchase.domain.rule.PurchaseRule;
import purchase.domain.status.*;
import purchase.persistence.PurchaseJpa;

import org.springframework.beans.factory.annotation.Qualifier;
import java.sql.SQLException;
import java.util.List;

@Service
public class PurchaseService {

    private static final Logger log = LoggerFactory.getLogger(PurchaseService.class);

    private final PurchaseRule rules;
    private final PurchasePolicy policy;
    private final PurchaseJpa db;
    private final BudgetPort budget;
    private final PurchaseApprovalTransactions approvalTransactions;

    public PurchaseService(
            @Qualifier("purchaseRule") PurchaseRule rules,
            PurchasePolicy policy,
            PurchaseJpa db,
            BudgetPort budget,
            PurchaseApprovalTransactions approvalTransactions
    ) {
        this.rules = rules;
        this.policy = policy;
        this.db = db;
        this.budget = budget;
        this.approvalTransactions = approvalTransactions;
    }

    public void move(Purchase purchase, PurchaseStatus targetStatus) {
        if (purchase == null || targetStatus == null) {
            throw new IllegalArgumentException("Purchase and target status are required");
        }
        rules.check(purchase, targetStatus);
        purchase.changeStatus(targetStatus);
    }

    @Transactional
    public Purchase register(Purchase purchase) {
        try {
            db.insert(purchase);
        } catch (DataIntegrityViolationException ex) {
            if (isUniqueConstraintViolation(ex)) {
                throw new DuplicatePurchase(purchase.getBusinessKey(), ex);
            }
            throw ex;
        }
        db.recordStatusChange(purchase.getId(), null, purchase.getStatus(), purchase.getCreatedBy(),
                "Purchase created", CorrelationIds.current());
        log.info("Purchase {} created by {}", purchase.getId().value(), purchase.getCreatedBy());
        return purchase;
    }

    @Transactional(readOnly = true)
    public List<Purchase> listVisibleTo(String actor, boolean manager) {
        if (!manager && (actor == null || actor.isBlank())) {
            throw new AccessDeniedException("Authenticated user identity is required");
        }
        return db.findAllVisibleTo(actor, manager);
    }

    @Transactional(readOnly = true)
    public Purchase getById(PurchaseId id, String actor, boolean manager) {
        Purchase purchase = db.findById(id).orElseThrow(() -> new PurchaseNotFound(id));
        ensureCanRead(purchase, actor, manager);
        return purchase;
    }

    @Transactional(readOnly = true)
    public List<PurchaseStatusChange> getStatusHistory(PurchaseId id, String actor, boolean manager) {
        Purchase purchase = db.findById(id).orElseThrow(() -> new PurchaseNotFound(id));
        ensureCanRead(purchase, actor, manager);
        return db.findStatusHistory(id);
    }

    @Transactional
    public Purchase submit(PurchaseId purchaseId, String actor) {
        Purchase purchase = loadForUpdate(purchaseId);
        ensureOwner(purchase, actor);
        PurchaseStatus previous = purchase.getStatus();
        move(purchase, new Submitted());
        persistTransition(purchase, previous, actor, "Submitted for manager approval");
        log.info("Purchase {} submitted by {}", purchaseId.value(), actor);
        return purchase;
    }

    public Purchase approve(PurchaseId purchaseId, String actor, boolean manager) {
        requireManager(manager);
        ApprovalReservation reservation = approvalTransactions.reserve(purchaseId);
        if (reservation.alreadyApproved()) {
            return reservation.purchase();
        }

        UUID operationId = reservation.operationId();
        try {

            budget.checkBudget(reservation.purchase(), "purchase-approval-" + purchaseId.value());
            Purchase approved = approvalTransactions.complete(
                    purchaseId, operationId, actor, CorrelationIds.current());
            log.info("Purchase {} approved by {}", purchaseId.value(), actor);
            return approved;
        } catch (RuntimeException ex) {
            try {
                approvalTransactions.release(purchaseId, operationId);
            } catch (RuntimeException releaseError) {
                log.error("Could not release approval reservation for purchase {}; it will expire after the configured TTL",
                        purchaseId.value(), releaseError);
            }
            if (ex instanceof DownstreamUnavailable || ex instanceof DownstreamRejected) {
                log.warn("Budget check failed for purchase {}: {}",
                        purchaseId.value(), ex.getClass().getSimpleName());
            }
            throw ex;
        }
    }

    @Transactional
    public Purchase confirmStockAvailability(PurchaseId purchaseId, String actor, boolean manager) {
        requireManager(manager);
        Purchase purchase = loadForUpdate(purchaseId);
        if (purchase.getStatus() instanceof Ordered || purchase.getStatus() instanceof Completed) {
            return purchase;
        }

        policy.check(purchase, new Ordered());
        PurchaseStatus previous = purchase.getStatus();
        purchase.markStockAvailable();
        move(purchase, new Ordered());
        persistTransition(purchase, previous, actor, "Stock availability confirmed");
        log.info("Stock confirmed for purchase {} by {}", purchaseId.value(), actor);
        return purchase;
    }

    @Transactional
    public Purchase confirmDelivery(PurchaseId purchaseId, String actor, boolean manager) {
        requireManager(manager);
        Purchase purchase = loadForUpdate(purchaseId);
        if (purchase.getStatus() instanceof Completed) {
            return purchase;
        }

        policy.check(purchase, new Completed());
        PurchaseStatus previous = purchase.getStatus();
        purchase.confirmDelivery();
        move(purchase, new Completed());
        persistTransition(purchase, previous, actor, "Delivery confirmed");
        log.info("Delivery confirmed for purchase {} by {}", purchaseId.value(), actor);
        return purchase;
    }

    private Purchase loadForUpdate(PurchaseId id) {
        return db.findByIdForUpdate(id).orElseThrow(() -> new PurchaseNotFound(id));
    }

    private void persistTransition(Purchase purchase, PurchaseStatus previous, String actor, String reason) {
        db.update(purchase);
        db.recordStatusChange(purchase.getId(), previous, purchase.getStatus(), actor,
                reason, CorrelationIds.current());
    }

    private void ensureCanRead(Purchase purchase, String actor, boolean manager) {
        if (!manager) {
            ensureOwner(purchase, actor);
        }
    }

    private void ensureOwner(Purchase purchase, String actor) {
        if (actor == null || !purchase.getCreatedBy().equals(actor)) {
            throw new AccessDeniedException("A requester can only access their own purchases");
        }
    }

    private void requireManager(boolean manager) {
        if (!manager) {
            throw new AccessDeniedException("Manager role required");
        }
    }

    private boolean isUniqueConstraintViolation(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof SQLException sqlException
                    && "23505".equals(sqlException.getSQLState())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
