package purchase.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.web.client.RestClient;
import purchase.config.DownstreamConfig;
import purchase.config.DownstreamProperties;
import purchase.domain.DownstreamRejected;
import purchase.domain.DownstreamUnavailable;
import purchase.domain.Purchase;
import purchase.domain.PurchaseId;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BudgetClientTest {

    @Test
    void timesOutAgainstRealSocketAfterTwoHundredMilliseconds() throws Exception {
        HttpServer server = server(exchange -> {
            try {
                Thread.sleep(1_000);
                exchange.sendResponseHeaders(204, -1);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {

            } finally {
                exchange.close();
            }
        });

        try {
            BudgetClient client = client(server, Duration.ofMillis(200));
            assertThrows(DownstreamUnavailable.class,
                    () -> client.checkBudget(purchase(), "purchase-approval-test"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void serverErrorIsUnavailableAndPostIsAttemptedOnce() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = server(exchange -> {
            calls.incrementAndGet();
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });

        try {
            BudgetClient client = client(server, Duration.ofSeconds(2));
            assertThrows(DownstreamUnavailable.class,
                    () -> client.checkBudget(purchase(), "purchase-approval-test"));
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void tooManyRequestsIsUnavailable() throws Exception {
        HttpServer server = server(exchange -> {
            exchange.sendResponseHeaders(429, -1);
            exchange.close();
        });

        try {
            assertThrows(DownstreamUnavailable.class,
                    () -> client(server, Duration.ofSeconds(2)).checkBudget(purchase(), "purchase-approval-test"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void clientErrorIsRejectedAndPostIsAttemptedOnce() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = server(exchange -> {
            calls.incrementAndGet();
            exchange.sendResponseHeaders(400, -1);
            exchange.close();
        });

        try {
            assertThrows(DownstreamRejected.class,
                    () -> client(server, Duration.ofSeconds(2)).checkBudget(purchase(), "purchase-approval-test"));
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sendsQuantityTimesUnitPriceAsBudgetAmount() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = server(exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });

        try {
            Purchase purchase = new Purchase(PurchaseId.newId(), "PR-AMOUNT", "Laptop", 3,
                    new BigDecimal("250000.00"));
            client(server, Duration.ofSeconds(2)).checkBudget(purchase, "purchase-approval-test");
            org.junit.jupiter.api.Assertions.assertTrue(requestBody.get().contains("\"amount\":750000.00"));
            org.junit.jupiter.api.Assertions.assertTrue(requestBody.get().contains("\"businessKey\":\"PR-AMOUNT\""));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sendsCurrentCorrelationIdToDownstream() throws Exception {
        AtomicReference<String> receivedId = new AtomicReference<>();
        AtomicReference<String> receivedIdempotencyKey = new AtomicReference<>();
        HttpServer server = server(exchange -> {
            receivedId.set(exchange.getRequestHeaders().getFirst("X-Correlation-Id"));
            receivedIdempotencyKey.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });

        try {
            MDC.put("correlationId", "purchase-test-123");
            client(server, Duration.ofSeconds(2)).checkBudget(purchase(), "purchase-approval-test");
            assertEquals("purchase-test-123", receivedId.get());
            assertEquals("purchase-approval-test", receivedIdempotencyKey.get());
        } finally {
            MDC.clear();
            server.stop(0);
        }
    }

    private BudgetClient client(HttpServer server, Duration timeout) {
        URI baseUrl = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        RestClient restClient = DownstreamConfig.downstream(
                RestClient.builder(), new DownstreamProperties(baseUrl, timeout));
        return new BudgetClient(restClient);
    }

    private HttpServer server(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/budget/check", handler);
        server.start();
        return server;
    }

    private Purchase purchase() {
        return new Purchase(PurchaseId.newId(), "PR-TEST", "Test item", 2,
                new BigDecimal("50.00"));
    }
}
