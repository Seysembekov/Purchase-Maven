package purchase.client;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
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

    public BudgetClient(RestClient downstreamRestClient) {
        this.restClient = downstreamRestClient;
    }

    @Override
    public void checkBudget(Purchase purchase) {
        BigDecimal amount = purchase.getPrice()
                .multiply(BigDecimal.valueOf(purchase.getQuantity()));

        try {
            restClient.post()
                    .uri("/api/v1/budget/check")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new BudgetCheckRequest(
                            purchase.getId().value(),
                            purchase.getBusinessKey(),
                            amount
                    ))
                    .retrieve()
                    .toBodilessEntity();
        } catch (ResourceAccessException ex) {
            throw new DownstreamUnavailable("downstream unavailable", ex);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (status == 429 || status >= 500) {
                throw new DownstreamUnavailable("downstream " + status, ex);
            }
            throw new DownstreamRejected("downstream " + status, ex);
        }
    }

    private record BudgetCheckRequest(
            String purchaseId,
            String businessKey,
            BigDecimal amount
    ) {
    }
}
