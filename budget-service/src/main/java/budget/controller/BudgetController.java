package budget.controller;

import budget.dto.BudgetCheckRequest;
import budget.service.BudgetService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/budget")
public class BudgetController {

    private static final Logger log = LoggerFactory.getLogger(BudgetController.class);

    private final BudgetService budgetService;

    public BudgetController(BudgetService budgetService) {
        this.budgetService = budgetService;
    }

    @PostMapping("/check")
    public ResponseEntity<Void> check(@Valid @RequestBody BudgetCheckRequest request) {
        log.info(
                "Budget check received for purchase={} businessKey={} amount={} correlationId={}",
                request.purchaseId(),
                request.businessKey(),
                request.amount(),
                request.correlationId()
        );
        budgetService.check(request);
        return ResponseEntity.ok().build();
    }
}
