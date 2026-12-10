package purchase.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import purchase.domain.BudgetPort;
import purchase.domain.DownstreamRejected;
import purchase.domain.DownstreamUnavailable;
import purchase.domain.Purchase;
import purchase.domain.PurchaseId;
import purchase.domain.rule.PurchasePolicy;
import purchase.domain.rule.PurchaseRule;
import purchase.domain.status.*;
import purchase.persistence.ApprovalReservation;
import purchase.persistence.PurchaseJpa;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PurchaseServiceTest {

    private PurchaseRule rules;
    private PurchasePolicy policy;
    private PurchaseJpa db;
    private BudgetPort budget;
    private PurchaseApprovalTransactions approvalTransactions;
    private PurchaseService service;

    @BeforeEach
    void setUp() {
        policy = new PurchasePolicy();
        rules = (purchase, target) -> {
            policy.check(purchase, target);
            if (target instanceof Approved && !purchase.isManagerApproved()) {
                throw new IllegalStateException("approval is required");
            }
            if (target instanceof Ordered && !purchase.isStockAvailable()) {
                throw new IllegalStateException("Product is not available");
            }
            if (target instanceof Completed && !purchase.isDeliveryConfirmed()) {
                throw new IllegalStateException("Delivery isn't confirmed");
            }
        };
        db = mock(PurchaseJpa.class);
        budget = mock(BudgetPort.class);
        approvalTransactions = mock(PurchaseApprovalTransactions.class);
        service = new PurchaseService(rules, policy, db, budget, approvalTransactions);
    }

    @Test
    void failedBudgetCheckReleasesReservationAndDoesNotCompleteApproval() {
        Purchase purchase = submittedPurchase("PR-BUDGET-FAIL");
        ApprovalReservation reservation = reservation(purchase);
        when(approvalTransactions.reserve(purchase.getId())).thenReturn(reservation);
        doThrow(new DownstreamUnavailable("timeout")).when(budget)
                .checkBudget(purchase, idempotencyKey(purchase));

        assertThrows(DownstreamUnavailable.class,
                () -> service.approve(purchase.getId(), "manager", true));

        assertEquals(new Submitted(), purchase.getStatus());
        assertFalse(purchase.isManagerApproved());
        verify(approvalTransactions).release(purchase.getId(), reservation.operationId());
        verify(approvalTransactions, never()).complete(any(), any(), any(), any());
    }

    @Test
    void rejectedBudgetCheckReleasesReservationAndDoesNotCompleteApproval() {
        Purchase purchase = submittedPurchase("PR-BUDGET-REJECT");
        ApprovalReservation reservation = reservation(purchase);
        when(approvalTransactions.reserve(purchase.getId())).thenReturn(reservation);
        doThrow(new DownstreamRejected("budget limit")).when(budget)
                .checkBudget(purchase, idempotencyKey(purchase));

        assertThrows(DownstreamRejected.class,
                () -> service.approve(purchase.getId(), "manager", true));

        assertEquals(new Submitted(), purchase.getStatus());
        assertFalse(purchase.isManagerApproved());
        verify(approvalTransactions).release(purchase.getId(), reservation.operationId());
        verify(approvalTransactions, never()).complete(any(), any(), any(), any());
    }

    @Test
    void successfulApprovalCompletesAfterBudgetCheck() {
        Purchase purchase = submittedPurchase("PR-APPROVE");
        ApprovalReservation reservation = reservation(purchase);
        when(approvalTransactions.reserve(purchase.getId())).thenReturn(reservation);
        when(approvalTransactions.complete(purchase.getId(), reservation.operationId(),
                "manager", "missing")).thenAnswer(invocation -> {
            purchase.markManagerApproved();
            purchase.changeStatus(new Approved());
            return purchase;
        });

        Purchase result = service.approve(purchase.getId(), "manager", true);

        assertEquals(new Approved(), result.getStatus());
        assertTrue(result.isManagerApproved());
        verify(budget, times(1)).checkBudget(purchase, idempotencyKey(purchase));
        verify(approvalTransactions).complete(eq(purchase.getId()), eq(reservation.operationId()),
                eq("manager"), anyString());
        verify(approvalTransactions, never()).release(any(), any());
    }

    @Test
    void repeatedApprovalIsIdempotentAndDoesNotCheckBudgetAgain() {
        Purchase purchase = submittedPurchase("PR-IDEMPOTENT");
        purchase.markManagerApproved();
        purchase.changeStatus(new Approved());
        when(approvalTransactions.reserve(purchase.getId()))
                .thenReturn(ApprovalReservation.alreadyApproved(purchase));

        assertEquals(new Approved(), service.approve(purchase.getId(), "manager", true).getStatus());

        verifyNoInteractions(budget);
        verify(approvalTransactions, never()).complete(any(), any(), any(), any());
    }

    @Test
    void requesterCannotApproveEvenWhenCallingApplicationServiceDirectly() {
        Purchase purchase = submittedPurchase("PR-NOT-MANAGER");

        assertThrows(AccessDeniedException.class,
                () -> service.approve(purchase.getId(), "alice", false));
        verifyNoInteractions(budget, approvalTransactions);
    }

    @Test
    void requesterCanOnlyReadOwnPurchase() {
        Purchase purchase = purchase("PR-OWNER", "alice");
        when(db.findById(purchase.getId())).thenReturn(Optional.of(purchase));

        assertThrows(AccessDeniedException.class,
                () -> service.getById(purchase.getId(), "bob", false));
        assertSame(purchase, service.getById(purchase.getId(), "alice", false));
        assertSame(purchase, service.getById(purchase.getId(), "manager", true));
    }

    @Test
    void fullLifecycleUsesOnlyAllowedTransitions() {
        Purchase purchase = purchase("PR-FULL-FLOW", "alice");
        when(db.findByIdForUpdate(purchase.getId())).thenReturn(Optional.of(purchase));
        ApprovalReservation reservation = reservation(purchase);
        when(approvalTransactions.reserve(purchase.getId())).thenReturn(reservation);
        when(approvalTransactions.complete(eq(purchase.getId()), eq(reservation.operationId()),
                eq("manager"), anyString())).thenAnswer(invocation -> {
            purchase.markManagerApproved();
            purchase.changeStatus(new Approved());
            return purchase;
        });

        service.submit(purchase.getId(), "alice");
        service.approve(purchase.getId(), "manager", true);
        service.confirmStockAvailability(purchase.getId(), "manager", true);
        service.confirmDelivery(purchase.getId(), "manager", true);

        assertEquals(new Completed(), purchase.getStatus());
        assertTrue(purchase.isManagerApproved());
        assertTrue(purchase.isStockAvailable());
        assertTrue(purchase.isDeliveryConfirmed());
        verify(db, times(3)).update(purchase);
        verify(db, times(3)).recordStatusChange(any(), any(), any(), any(), any(), any());
    }

    private ApprovalReservation reservation(Purchase purchase) {
        return new ApprovalReservation(purchase, UUID.randomUUID(), false);
    }

    private String idempotencyKey(Purchase purchase) {
        return "purchase-approval-" + purchase.getId().value();
    }

    private Purchase submittedPurchase(String businessKey) {
        Purchase purchase = purchase(businessKey, "alice");
        purchase.changeStatus(new Submitted());
        return purchase;
    }

    private Purchase purchase(String businessKey, String createdBy) {
        return new Purchase(PurchaseId.newId(), businessKey, "Laptop", 2,
                new BigDecimal("250000.00"), createdBy);
    }
}
