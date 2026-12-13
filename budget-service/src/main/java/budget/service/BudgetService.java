package budget.service;

import budget.config.BudgetProperties;
import budget.domain.BudgetExceededException;
import budget.dto.BudgetCheckRequest;
import org.springframework.stereotype.Service;

@Service
public class BudgetService {

    private final BudgetProperties properties;

    public BudgetService(BudgetProperties properties) {
        this.properties = properties;
    }

    public void check(BudgetCheckRequest request) {
        if (request.amount().compareTo(properties.maxAmount()) > 0) {
            throw new BudgetExceededException(
                    "Purchase amount exceeds the configured budget limit"
            );
        }
    }
}
