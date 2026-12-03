package purchase.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import purchase.domain.BudgetPort;
import purchase.domain.DownstreamRejected;
import purchase.domain.DownstreamUnavailable;
import purchase.domain.Purchase;
import purchase.domain.PurchaseId;
import purchase.domain.PurchasePort;
import purchase.domain.rule.PurchaseRule;
import purchase.domain.status.*;
import purchase.persistence.PurchaseJpa;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
class PurchaseServiceTest {

    @Autowired
    private PurchaseService service;

    @Test
    void purchaseCanCompleteWorkflow() {
        Purchase purchase = purchase("PR-FLOW");

        service.move(purchase, new Submitted());

        purchase.markManagerApproved();
        service.move(purchase, new Approved());

        purchase.markStockAvailable();
        service.move(purchase, new Ordered());

        purchase.confirmDelivery();
        service.move(purchase, new Completed());

        assertEquals(
                new Completed(),
                purchase.getStatus()
        );
    }

    @Test
    void cannotApproveWithoutApproval() {
        Purchase purchase = purchase("PR-APPROVAL");

        service.move(purchase, new Submitted());

        assertThrows(
                IllegalStateException.class,
                () -> service.move(
                        purchase,
                        new Approved()
                )
        );
    }

    @Test
    void sendsStatusToMockedPort() {
        PurchaseRule rules = mock(PurchaseRule.class);
        PurchaseJpa db = mock(PurchaseJpa.class);
        PurchasePort port = mock(PurchasePort.class);
        BudgetPort budget = mock(BudgetPort.class);

        PurchaseService testService =
                new PurchaseService(rules, db, port, budget);

        Purchase purchase = purchase("PR-MOCK");

        testService.move(purchase, new Submitted());

        verify(port).statusChanged(
                purchase.getId(),
                new Submitted()
        );

        verifyNoMoreInteractions(port);
    }


    @Test
    void failedBudgetCheckLeavesPurchaseSubmitted() {
        PurchaseRule rules = (purchase, target) -> { };
        PurchaseJpa db = mock(PurchaseJpa.class);
        PurchasePort port = mock(PurchasePort.class);
        BudgetPort budget = mock(BudgetPort.class);
        Purchase purchase = purchase("PR-BUDGET-FAIL");
        purchase.changeStatus(new Submitted());
        when(db.findById(purchase.getId())).thenReturn(Optional.of(purchase));
        doThrow(new DownstreamUnavailable("downstream unavailable"))
                .when(budget).checkBudget(purchase);

        PurchaseService testService = new PurchaseService(rules, db, port, budget);

        assertThrows(DownstreamUnavailable.class,
                () -> testService.approve(purchase.getId(), "manager"));
        assertEquals(new Submitted(), purchase.getStatus());
        verify(db, never()).update(any(Purchase.class));
        verify(budget, times(1)).checkBudget(purchase);
    }


    @Test
    void rejectedBudgetCheckLeavesPurchaseSubmitted() {
        PurchaseRule rules = (purchase, target) -> { };
        PurchaseJpa db = mock(PurchaseJpa.class);
        PurchasePort port = mock(PurchasePort.class);
        BudgetPort budget = mock(BudgetPort.class);
        Purchase purchase = purchase("PR-BUDGET-REJECTED");
        purchase.changeStatus(new Submitted());
        when(db.findById(purchase.getId())).thenReturn(Optional.of(purchase));
        doThrow(new DownstreamRejected("downstream 400"))
                .when(budget).checkBudget(purchase);

        PurchaseService testService = new PurchaseService(rules, db, port, budget);

        assertThrows(DownstreamRejected.class,
                () -> testService.approve(purchase.getId(), "manager"));
        assertEquals(new Submitted(), purchase.getStatus());
        verify(db, never()).update(any(Purchase.class));
        verify(budget, times(1)).checkBudget(purchase);
        verifyNoInteractions(port);
    }

    @Test
    void repeatedApprovalDoesNotCheckBudgetTwice() {
        PurchaseRule rules = (purchase, target) -> { };
        PurchaseJpa db = mock(PurchaseJpa.class);
        PurchasePort port = mock(PurchasePort.class);
        BudgetPort budget = mock(BudgetPort.class);
        Purchase purchase = purchase("PR-BUDGET-ONCE");
        purchase.changeStatus(new Submitted());
        when(db.findById(purchase.getId())).thenReturn(Optional.of(purchase));

        PurchaseService testService = new PurchaseService(rules, db, port, budget);

        assertEquals(new Approved(), testService.approve(purchase.getId(), "manager").getStatus());
        assertEquals(new Approved(), testService.approve(purchase.getId(), "manager").getStatus());

        verify(budget, times(1)).checkBudget(purchase);
        verify(db, times(1)).update(purchase);
    }

    private Purchase purchase(String key) {
        return new Purchase(
                PurchaseId.newId(),
                key,
                "Laptop",
                1,
                new BigDecimal("100.00")
        );
    }
}