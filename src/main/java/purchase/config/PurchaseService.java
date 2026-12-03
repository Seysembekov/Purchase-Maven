package purchase.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.security.access.prepost.PreAuthorize;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import purchase.domain.BudgetPort;
import purchase.domain.DownstreamRejected;
import purchase.domain.DownstreamUnavailable;
import purchase.domain.DuplicatePurchase;
import purchase.domain.Purchase;
import purchase.domain.PurchasePort;
import purchase.domain.PurchaseId;
import purchase.domain.PurchaseNotFound;
import purchase.domain.rule.PurchaseRule;
import purchase.domain.status.PurchaseStatus;
import purchase.domain.status.Submitted;
import purchase.domain.status.Approved;
import purchase.persistence.PurchaseJpa;

import java.math.BigDecimal;
import java.sql.SQLException;

@Service
public class PurchaseService {

    private static final Logger log = LoggerFactory.getLogger(PurchaseService.class);
    private final PurchaseRule rules;
    private final PurchaseJpa db;
    private final PurchasePort port;
    private final BudgetPort budget;

    public PurchaseService(
            @Qualifier("purchaseRule") PurchaseRule rules,
            PurchaseJpa db,
            PurchasePort port,
            BudgetPort budget
    ) {
        this.rules = rules;
        this.db = db;
        this.port = port;
        this.budget = budget;
    }

    public void move(
            Purchase purchase,
            PurchaseStatus targetStatus
    ) {
        if (purchase == null || targetStatus == null) {
            throw new IllegalArgumentException(
                    "Purchase and target status are required"
            );
        }

        rules.check(purchase, targetStatus);

        purchase.changeStatus(targetStatus);

        port.statusChanged(
                purchase.getId(),
                targetStatus
        );
    }

    @Transactional
    @PreAuthorize("hasAnyRole('REQUESTER', 'MANAGER')")
    public Purchase submit(PurchaseId purchaseId, String name) {
        Purchase purchase = db.findById(purchaseId)
                .orElseThrow(() -> new PurchaseNotFound(purchaseId));

        move(purchase, new Submitted());
        db.update(purchase);

        log.info("Purchase {} submitted", purchaseId.value());
        return purchase;
    }

    @Transactional
    @PreAuthorize("hasRole('MANAGER')")
    public Purchase approve(PurchaseId purchaseId, String name) {
        Purchase purchase = db.findById(purchaseId)
                .orElseThrow(() -> new PurchaseNotFound(purchaseId));

        // A repeated approval is idempotent: do not reserve/check the budget twice.
        if (purchase.getStatus() instanceof Approved) {
            return purchase;
        }

        // The check is required and must succeed before the status can change.
        purchase.markManagerApproved();
        rules.check(purchase, new Approved());
        try {
            budget.checkBudget(purchase);
        } catch (DownstreamUnavailable ex) {
            log.info("downstream unavailable");
            throw ex;
        } catch (DownstreamRejected ex) {
            log.info("downstream rejected");
            throw ex;
        }

        move(purchase, new Approved());
        db.update(purchase);

        log.info("Purchase {} approved", purchaseId.value());
        return purchase;
    }

    @Transactional
    public void register(Purchase purchase) {
        try {
            db.insert(purchase);
            db.flush();

        } catch (DataIntegrityViolationException ex) {
            if (isUniqueConstraintViolation(ex)) {
                throw new DuplicatePurchase(
                        purchase.getBusinessKey(),
                        ex
                );
            }

            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public Purchase getById(PurchaseId id) {
        return db.findById(id)
                .orElseThrow(() -> new PurchaseNotFound(id));
    }

    @Transactional
    public void insertTwice(String businessKey) {
        Purchase first = new Purchase(
                PurchaseId.newId(),
                businessKey,
                "Test product",
                1,
                BigDecimal.ONE
        );

        Purchase second = new Purchase(
                PurchaseId.newId(),
                businessKey,
                "Second product",
                1,
                BigDecimal.TEN
        );

        db.insert(first);

        try {
            db.insert(second);
            db.flush();

        } catch (DataIntegrityViolationException ex) {
            if (isUniqueConstraintViolation(ex)) {
                throw new DuplicatePurchase(
                        businessKey,
                        ex
                );
            }

            throw ex;
        }
    }

    private boolean isUniqueConstraintViolation(
            Throwable error
    ) {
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

