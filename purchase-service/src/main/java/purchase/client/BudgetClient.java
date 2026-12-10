package purchase.client;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import purchase.domain.BudgetPort;
import purchase.domain.DownstreamRejected;
import purchase.domain.DownstreamUnavailable;
import purchase.domain.Purchase;

import java.math.BigDecimal;

@Component
public class BudgetClient implements BudgetPort {

    private final RestClient restClient;

    public BudgetClient(RestClient budgetRestClient) {
        this.restClient = budgetRestClient;
    }

    @Override
    public void checkBudget(Purchase purchase, String idempotencyKey) {
        BigDecimal amount = purchase.getPrice().multiply(BigDecimal.valueOf(purchase.getQuantity()));
        try {
            restClient.post()
                    .uri("/api/v1/budget/check")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Idempotency-Key", idempotencyKey)
                    .body(new BudgetCheckRequest(
                            purchase.getId().value(), purchase.getBusinessKey(), amount))
                    .retrieve()
                    .toBodilessEntity();
        } catch (ResourceAccessException ex) {
            throw new DownstreamUnavailable("Budget Service is unavailable", ex);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (status == 429 || status >= 500) {
                throw new DownstreamUnavailable("Budget Service returned " + status, ex);
            }
            throw new DownstreamRejected("Budget Service rejected the request", ex);
        } catch (RestClientException ex) {

            throw new DownstreamUnavailable("Could not process the Budget Service response", ex);
        }
    }

    private record BudgetCheckRequest(String purchaseId, String businessKey, BigDecimal amount) {
    }
}
