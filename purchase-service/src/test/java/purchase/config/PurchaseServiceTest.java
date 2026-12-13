package purchase.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import purchase.domain.BudgetPort;
import purchase.domain.BudgetExceededException;
import purchase.domain.Purchase;
import purchase.domain.PurchaseId;

import purchase.domain.rule.*;
import purchase.domain.status.*;

import purchase.persistence.PurchaseJpa;
import purchase.events.PurchaseChangedEvent;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PurchaseServiceTest {

    private PurchasePolicy policy;
    private BudgetPort budgetPort;
    private PurchaseRule rules;
    private BudgetPolicy budgetPolicy;
    private PurchaseJpa db;
    private ApplicationEventPublisher eventPublisher;
    private PurchaseService service;

    @BeforeEach
    void setUp() {

        policy = new PurchasePolicy();
        budgetPolicy = new BudgetPolicy(
                new BigDecimal("1000000.00")
        );
        budgetPort = mock(BudgetPort.class);

        DraftRule draft = new DraftRule();
        ApprovalRule approval = new ApprovalRule();
        OrderRule order = new OrderRule();
        CompletionRule completion = new CompletionRule();

        rules = (purchase, target) -> {
            policy.check(purchase, target);
            draft.check(purchase, target);
            approval.check(purchase, target);
            order.check(purchase, target);
            completion.check(purchase, target);
        };

        db = mock(PurchaseJpa.class);
        eventPublisher = mock(ApplicationEventPublisher.class);

        service = new PurchaseService(
                rules,
                policy,
                budgetPolicy,
                budgetPort,
                db,
                eventPublisher
        );
    }

    @Test
    void approvalIsRejectedWhenPurchaseTotalExceedsConfiguredLimit() {

        Purchase purchase = submittedPurchase(
                "PR-BUDGET-FAIL",
                2,
                "600000.00"
        );

        when(db.findByIdForUpdate(purchase.getId()))
                .thenReturn(Optional.of(purchase));

        assertThrows(
                BudgetExceededException.class,
                () -> service.approve(purchase.getId(), "manager", true)
        );

        assertEquals(new Submitted(), purchase.getStatus());
        assertFalse(purchase.isManagerApproved());
        verifyNoInteractions(budgetPort);
        verify(db, never()).update(any());

        verify(db, never()).recordStatusChange(
                any(), any(), any(), any(), any(), any()
        );
    }

    @Test
    void approvalSucceedsWhenPurchaseTotalEqualsConfiguredLimit() {

        Purchase purchase = submittedPurchase(
                "PR-BUDGET-BOUNDARY",
                2,
                "500000.00"
        );

        when(db.findByIdForUpdate(purchase.getId()))
                .thenReturn(Optional.of(purchase));

        Purchase result = service.approve(
                purchase.getId(),
                "manager",
                true
        );

        assertEquals(new Approved(), result.getStatus());
        assertTrue(result.isManagerApproved());

        verify(db).update(purchase);
        verify(budgetPort).check(purchase);
        verify(db).recordStatusChange(
                any(),
                any(),
                any(),
                eq("manager"),
                eq("Manager approved after budget validation"),
                any()
        );
    }

    @Test
    void repeatedApprovalIsIdempotent() {

        Purchase purchase = submittedPurchase(
                "PR-IDEMPOTENT",
                1,
                "100.00"
        );

        purchase.markManagerApproved();
        purchase.changeStatus(new Approved());

        when(db.findByIdForUpdate(purchase.getId()))
                .thenReturn(Optional.of(purchase));

        Purchase result = service.approve(
                purchase.getId(),
                "manager",
                true
        );

        assertSame(purchase, result);

        verify(db, never()).update(any());
        verifyNoInteractions(budgetPort);
        verify(db, never()).recordStatusChange(
                any(), any(), any(), any(), any(), any()
        );
    }

    @Test
    void requesterCannotApproveEvenWhenCallingApplicationServiceDirectly() {

        Purchase purchase = submittedPurchase(
                "PR-NOT-MANAGER",
                1,
                "100.00"
        );

        assertThrows(
                AccessDeniedException.class,
                () -> service.approve(purchase.getId(), "alice", false)
        );

        verifyNoInteractions(db);
    }

    @Test
    void requesterCanOnlyReadOwnPurchase() {

        Purchase purchase = purchase(
                "PR-OWNER",
                "alice",
                1,
                "100.00"
        );

        when(db.findById(purchase.getId()))
                .thenReturn(Optional.of(purchase));

        assertThrows(
                AccessDeniedException.class,
                () -> service.getById(purchase.getId(), "bob", false)
        );

        assertSame(
                purchase,
                service.getById(purchase.getId(), "alice", false)
        );

        assertSame(
                purchase,
                service.getById(purchase.getId(), "manager", true)
        );
    }

    @Test
    void fullLifecycleUsesOnlyAllowedTransitions() {

        Purchase purchase = purchase(
                "PR-FULL-FLOW",
                "alice",
                3,
                "250000.00"
        );

        when(db.findByIdForUpdate(purchase.getId()))
                .thenReturn(Optional.of(purchase));

        service.submit(purchase.getId(), "alice");

        service.approve(
                purchase.getId(),
                "manager",
                true
        );

        service.confirmStockAvailability(
                purchase.getId(),
                "manager",
                true
        );

        service.confirmDelivery(
                purchase.getId(),
                "manager",
                true
        );

        assertEquals(new Completed(), purchase.getStatus());

        assertTrue(purchase.isManagerApproved());
        assertTrue(purchase.isStockAvailable());
        assertTrue(purchase.isDeliveryConfirmed());

        verify(db, times(4)).update(purchase);

        verify(db, times(4)).recordStatusChange(
                any(), any(), any(), any(), any(), any()
        );

        verify(eventPublisher, times(4)).publishEvent(any(PurchaseChangedEvent.class));
    }

    private Purchase submittedPurchase(
            String businessKey,
            int quantity,
            String price
    ) {

        Purchase purchase = purchase(
                businessKey,
                "alice",
                quantity,
                price
        );

        purchase.changeStatus(new Submitted());

        return purchase;
    }

    private Purchase purchase(
            String businessKey,
            String createdBy,
            int quantity,
            String price
    ) {

        return new Purchase(
                PurchaseId.newId(),
                businessKey,
                "Laptop",
                quantity,
                new BigDecimal(price),
                createdBy
        );
    }
}