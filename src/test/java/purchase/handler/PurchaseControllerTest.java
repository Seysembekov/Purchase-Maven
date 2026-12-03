
package purchase.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import purchase.config.Application;
import purchase.config.PurchaseService;
import purchase.domain.DownstreamRejected;
import purchase.domain.DownstreamUnavailable;
import purchase.domain.DuplicatePurchase;
import purchase.domain.Purchase;
import purchase.domain.PurchaseId;
import purchase.domain.PurchaseNotFound;
import purchase.domain.status.Approved;
import purchase.security.CorrelationIdFilter;
import purchase.security.SecurityConfig;
import purchase.security.JwtAuthenticationEntryPoint;
import purchase.security.CustomAccessDeniedHandler;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {
        PurchaseController.class,
        MeController.class
})
@ContextConfiguration(classes = Application.class)
@Import({
        SecurityConfig.class,
        CorrelationIdFilter.class,
        PurchaseExceptionHandler.class,
        JwtAuthenticationEntryPoint.class,
        CustomAccessDeniedHandler.class
})
class PurchaseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PurchaseService service;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private RequestPostProcessor requester() {
        return jwt()
                .jwt(token -> token
                        .subject("requester-dev")
                        .claim("token_type", "access")
                        .claim("roles", List.of("REQUESTER"))
                )
                .authorities(
                        new SimpleGrantedAuthority("ROLE_REQUESTER")
                );
    }


    private RequestPostProcessor manager() {
        return jwt()
                .jwt(token -> token
                        .subject("manager-dev")
                        .claim("token_type", "access")
                        .claim("roles", List.of("MANAGER")))
                .authorities(new SimpleGrantedAuthority("ROLE_MANAGER"));
    }

    private Jwt testJwt(String token, String username, String role) {
        Instant now = Instant.now();

        return Jwt.withTokenValue(token)
                .header("alg", "HS256")
                .subject(username)
                .claim("token_type", "access")
                .claim("roles", List.of(role))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .build();
    }

    @Test
    void anonymousReadReturns401() throws Exception {
        mockMvc.perform(get(
                        "/api/v1/purchases/" + UUID.randomUUID()
                ).header("X-Correlation-Id", "desk-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Correlation-Id", "desk-401"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"))
                .andExpect(jsonPath("$.correlationId").value("desk-401"));

        verifyNoInteractions(service);
    }

    @Test
    void createPurchaseReturns201() throws Exception {
        mockMvc.perform(post("/api/v1/purchases")
                        .with(requester())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey": "PR-001",
                                  "title": "Laptop"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.businessKey").value("PR-001"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.title").value("Laptop"));

        verify(service).register(any(Purchase.class));
    }

    @Test
    void missingPurchaseReturns404() throws Exception {
        String id = UUID.randomUUID().toString();

        when(service.getById(any(PurchaseId.class)))
                .thenThrow(new PurchaseNotFound(new PurchaseId(id)));

        mockMvc.perform(get("/api/v1/purchases/" + id)
                        .with(requester()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("purchase not found"));
    }

    @Test
    void blankTitleReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/purchases")
                        .with(requester())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "test-123")
                        .content("""
                                {
                                  "businessKey": "PR-002",
                                  "title": "   "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("title")))
                .andExpect(header().string("X-Correlation-Id", "test-123"))
                .andExpect(jsonPath("$.correlationId").value("test-123"));

        verify(service, never()).register(any(Purchase.class));
    }

    @Test
    void getPurchaseReturns200() throws Exception {
        String id = UUID.randomUUID().toString();

        Purchase purchase = new Purchase(
                new PurchaseId(id),
                "PR-003",
                "Monitor",
                1,
                BigDecimal.ZERO
        );

        when(service.getById(any(PurchaseId.class)))
                .thenReturn(purchase);

        mockMvc.perform(get("/api/v1/purchases/" + id)
                        .with(requester()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.businessKey").value("PR-003"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.title").value("Monitor"));
    }

    @Test
    void invalidUuidReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/purchases/not-a-uuid")
                        .with(requester()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("id must be a UUID"));
    }

    @Test
    void duplicatePurchaseReturns409() throws Exception {
        doThrow(new DuplicatePurchase("PR-004", null))
                .when(service).register(any(Purchase.class));

        mockMvc.perform(post("/api/v1/purchases")
                        .with(requester())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey": "PR-004",
                                  "title": "Keyboard"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));
    }

    @Test
    void anonymousApprovalReturns401() throws Exception {
        mockMvc.perform(post(
                        "/api/v1/purchases/" + UUID.randomUUID() + "/approve"
                ))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(service);
    }

    @Test
    void requesterCannotApprove() throws Exception {
        when(jwtDecoder.decode("requester-token"))
                .thenReturn(testJwt(
                        "requester-token",
                        "requester-dev",
                        "REQUESTER"
                ));

        mockMvc.perform(post(
                        "/api/v1/purchases/" + UUID.randomUUID() + "/approve"
                )
                        .header("Authorization", "Bearer requester-token")
                        .header("X-Correlation-Id", "desk-403"))
                .andExpect(status().isForbidden())
                .andExpect(header().string("X-Correlation-Id", "desk-403"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message")
                        .value("not allowed for your role"))
                .andExpect(jsonPath("$.correlationId").value("desk-403"));

        verifyNoInteractions(service);
    }

    @Test
    void managerCanApprove() throws Exception {
        String id = UUID.randomUUID().toString();

        Purchase approved = new Purchase(
                new PurchaseId(id),
                "PR-005",
                "Laptop",
                1,
                BigDecimal.ZERO
        );

        approved.changeStatus(new Approved());

        when(service.approve(
                new PurchaseId(id),
                "manager-dev"
        )).thenReturn(approved);

        when(jwtDecoder.decode("manager-token"))
                .thenReturn(testJwt(
                        "manager-token",
                        "manager-dev",
                        "MANAGER"
                ));

        mockMvc.perform(post(
                        "/api/v1/purchases/" + id + "/approve"
                )
                        .header("Authorization", "Bearer manager-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        verify(service).approve(
                new PurchaseId(id),
                "manager-dev"
        );
    }


    @Test
    void generatedCorrelationIdIsSharedByResponseHeaderAndErrorBody() throws Exception {
        var result = mockMvc.perform(get("/api/v1/purchases/not-a-uuid").with(requester()))
                .andExpect(status().isBadRequest())
                .andReturn();

        String headerId = result.getResponse().getHeader("X-Correlation-Id");
        String bodyId = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("correlationId").asText();
        org.junit.jupiter.api.Assertions.assertEquals(headerId, bodyId);
        org.junit.jupiter.api.Assertions.assertEquals(headerId,
                UUID.fromString(headerId).toString());
    }

    @Test
    void longCorrelationIdIsReplacedOnce() throws Exception {
        String tooLong = "x".repeat(65);
        var result = mockMvc.perform(get("/api/v1/purchases/not-a-uuid")
                        .with(requester())
                        .header("X-Correlation-Id", tooLong))
                .andExpect(status().isBadRequest())
                .andReturn();

        String headerId = result.getResponse().getHeader("X-Correlation-Id");
        String bodyId = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("correlationId").asText();
        org.junit.jupiter.api.Assertions.assertEquals(headerId, bodyId);
        org.junit.jupiter.api.Assertions.assertNotEquals(tooLong, headerId);
    }

    @Test
    void requiredBudgetTimeoutReturns503AndKeepsCorrelationId() throws Exception {
        String id = UUID.randomUUID().toString();
        when(service.approve(any(PurchaseId.class), eq("manager-dev")))
                .thenThrow(new DownstreamUnavailable("downstream unavailable"));

        mockMvc.perform(post("/api/v1/purchases/" + id + "/approve")
                        .with(manager())
                        .header("X-Correlation-Id", "purchase-503"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("X-Correlation-Id", "purchase-503"))
                .andExpect(jsonPath("$.code").value("DOWNSTREAM"))
                .andExpect(jsonPath("$.message").value("downstream unavailable"))
                .andExpect(jsonPath("$.correlationId").value("purchase-503"));
    }

    @Test
    void requiredBudgetRejectionReturns422() throws Exception {
        String id = UUID.randomUUID().toString();
        when(service.approve(any(PurchaseId.class), eq("manager-dev")))
                .thenThrow(new DownstreamRejected("downstream 400"));

        mockMvc.perform(post("/api/v1/purchases/" + id + "/approve")
                        .with(manager())
                        .header("X-Correlation-Id", "purchase-422"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(header().string("X-Correlation-Id", "purchase-422"))
                .andExpect(jsonPath("$.code").value("DOWNSTREAM_REJECTED"))
                .andExpect(jsonPath("$.message")
                        .value("downstream rejected the request"))
                .andExpect(jsonPath("$.correlationId").value("purchase-422"));
    }

    @Test
    void meReturnsCurrentUser() throws Exception {
        mockMvc.perform(get("/api/me")
                        .with(requester()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("requester-dev"))
                .andExpect(jsonPath("$.authorities[0]")
                        .value("ROLE_REQUESTER"));
    }

    @Test
    void invalidBearerTokenReturnsCustom401Body() throws Exception {
        when(jwtDecoder.decode("bad-token"))
                .thenThrow(new BadJwtException("invalid token"));

        mockMvc.perform(get("/api/me")
                        .header("Authorization", "Bearer bad-token")
                        .header("X-Correlation-Id", "bad-token-request"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"))
                .andExpect(jsonPath("$.correlationId")
                        .value("bad-token-request"));
    }
}
