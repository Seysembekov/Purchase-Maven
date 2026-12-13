
package purchase.client;

import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import purchase.domain.BudgetPort;
import purchase.domain.DownstreamRejected;
import purchase.domain.DownstreamUnavailable;
import purchase.domain.Purchase;
import purchase.security.CorrelationIds;

import java.math.BigDecimal;

@Component
public class BudgetClient implements BudgetPort {



    private final RestClient budgetRestClient;

    public BudgetClient(RestClient budgetRestClient) {
        this.budgetRestClient = budgetRestClient;
    }

    @Override
    public void check(Purchase purchase) {

        BigDecimal amount = purchase.getPrice()
                .multiply(BigDecimal.valueOf(purchase.getQuantity()));

        BudgetCheckRequest request = new BudgetCheckRequest(
                purchase.getId().value(),
                purchase.getBusinessKey(),
                amount,
                CorrelationIds.current()
        );

        try {

            budgetRestClient.post()
                    .uri("/api/v1/budget/check")
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();

        } catch (RestClientResponseException ex) {

            int status = ex.getStatusCode().value();

            if (status == 429 || status >= 500) {
                throw new DownstreamUnavailable(
                        "Budget service is unavailable: HTTP " + status,
                        ex
                );
            }

            if (status >= 400 && status < 500) {
                throw new DownstreamRejected(
                        "Budget service rejected the request: HTTP " + status,
                        ex
                );
            }

            throw new DownstreamUnavailable(
                    "Unexpected Budget service response: HTTP " + status,
                    ex
            );

        } catch (ResourceAccessException ex) {

            throw new DownstreamUnavailable(
                    "Budget service connection failed or timed out",
                    ex
            );
        }
    }

    @Override
    public void checkBudget(Purchase purchase, String idempotencyKey) {

    }
}
