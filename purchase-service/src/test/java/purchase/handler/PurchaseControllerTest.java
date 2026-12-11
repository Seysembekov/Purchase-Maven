package purchase.handler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import purchase.config.Application;
import purchase.domain.BudgetPort;
import purchase.domain.DownstreamUnavailable;
import purchase.domain.Purchase;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = Application.class)
@AutoConfigureMockMvc
class PurchaseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private BudgetPort budgetPort;

    @BeforeEach
    void cleanDatabase() {
        jdbc.update("DELETE FROM purchase_status_history");
        jdbc.update("DELETE FROM purchase_request");

        reset(budgetPort);
    }

    private RequestPostProcessor requester(String subject) {
        return jwt().jwt(token -> token
                        .subject(subject)
                        .claim("token_type", "access")
                        .claim("roles", java.util.List.of("REQUESTER")))
                .authorities(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                "ROLE_REQUESTER"
                        )
                );
    }

    private RequestPostProcessor manager() {
        return jwt().jwt(token -> token
                        .subject("manager-one")
                        .claim("token_type", "access")
                        .claim("roles", java.util.List.of("MANAGER")))
                .authorities(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                "ROLE_MANAGER"
                        )
                );
    }

    @Test
    void requesterCreatesPurchaseAndOwnsIt() throws Exception {
        mockMvc.perform(post("/api/v1/purchases")
                        .with(requester("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey":"PR-HTTP-001",
                                  "title":"Laptop",
                                  "quantity":2,
                                  "price":250000.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.businessKey").value("PR-HTTP-001"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.createdBy").value("alice"));
    }

    @Test
    void requesterCannotReadAnotherUsersPurchaseButManagerCan() throws Exception {
        String response = mockMvc.perform(post("/api/v1/purchases")
                        .with(requester("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey":"PR-HTTP-002",
                                  "title":"Monitor",
                                  "quantity":1,
                                  "price":100.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String id = com.jayway.jsonpath.JsonPath.read(
                response,
                "$.id"
        );

        mockMvc.perform(get("/api/v1/purchases/" + id)
                        .with(requester("bob")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(get("/api/v1/purchases/" + id)
                        .with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdBy").value("alice"));
    }

    @Test
    void requesterCannotApprove() throws Exception {
        mockMvc.perform(post(
                        "/api/v1/purchases/00000000-0000-0000-0000-000000000001/approve"
                ).with(requester("alice")))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymousRequestIsRejected() throws Exception {
        mockMvc.perform(get(
                        "/api/v1/purchases/00000000-0000-0000-0000-000000000001"
                ))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void completeLifecycleAndPersistStatusHistory() throws Exception {

        String response = mockMvc.perform(post("/api/v1/purchases")
                        .with(requester("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey":"PR-HTTP-FLOW",
                                  "title":"Laptop",
                                  "quantity":3,
                                  "price":250000.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String id = com.jayway.jsonpath.JsonPath.read(
                response,
                "$.id"
        );

        mockMvc.perform(post(
                        "/api/v1/purchases/" + id + "/submit"
                ).with(requester("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        mockMvc.perform(post(
                        "/api/v1/purchases/" + id + "/approve"
                ).with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.managerApproved").value(true));

        mockMvc.perform(post(
                        "/api/v1/purchases/" + id + "/stock-confirmation"
                ).with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ORDERED"))
                .andExpect(jsonPath("$.stockAvailable").value(true));

        mockMvc.perform(post(
                        "/api/v1/purchases/" + id + "/delivery-confirmation"
                ).with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.deliveryConfirmed").value(true));

        mockMvc.perform(get(
                        "/api/v1/purchases/" + id + "/history"
                ).with(requester("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].newStatus").value("DRAFT"))
                .andExpect(jsonPath("$[1].newStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$[2].newStatus").value("APPROVED"))
                .andExpect(jsonPath("$[3].newStatus").value("ORDERED"))
                .andExpect(jsonPath("$[4].newStatus").value("COMPLETED"))
                .andExpect(jsonPath("$[0].changeReason").value("Purchase created"))
                .andExpect(jsonPath("$[2].changeReason").value(
                        "Manager approved after successful budget check"
                ))
                .andExpect(jsonPath("$[2].correlationId").isNotEmpty());

        mockMvc.perform(post(
                        "/api/v1/purchases/" + id + "/approve"
                ).with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        verify(
                budgetPort,
                times(1)
        ).checkBudget(any(Purchase.class), anyString());
    }

    @Test
    void requesterListContainsOnlyOwnPurchasesAndManagerListContainsAll() throws Exception {
        mockMvc.perform(post("/api/v1/purchases")
                        .with(requester("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey":"PR-LIST-ALICE",
                                  "title":"Laptop",
                                  "quantity":1,
                                  "price":100.00
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/purchases")
                        .with(requester("bob"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey":"PR-LIST-BOB",
                                  "title":"Monitor",
                                  "quantity":2,
                                  "price":200.00
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/purchases").with(requester("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$[0].createdBy").value("alice"));

        mockMvc.perform(get("/api/v1/purchases").with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(2)));
    }

    @Test
    void stableUserIdClaimIsUsedAsPurchaseOwnerWhenProvided() throws Exception {
        String userId = UUID.randomUUID().toString();

        RequestPostProcessor requesterWithUserId = jwt().jwt(token -> token
                        .subject("alice")
                        .claim("user_id", userId)
                        .claim("token_type", "access")
                        .claim("roles", java.util.List.of("REQUESTER")))
                .authorities(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                "ROLE_REQUESTER"
                        )
                );

        mockMvc.perform(post("/api/v1/purchases")
                        .with(requesterWithUserId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey":"PR-STABLE-OWNER",
                                  "title":"Laptop",
                                  "quantity":1,
                                  "price":100.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value(userId));
    }

    @Test
    void activeApprovalReservationReturnsConflictWithoutCallingBudget() throws Exception {
        String response = mockMvc.perform(post("/api/v1/purchases")
                        .with(requester("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey":"PR-APPROVAL-BUSY",
                                  "title":"Laptop",
                                  "quantity":1,
                                  "price":100.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String id = com.jayway.jsonpath.JsonPath.read(
                response,
                "$.id"
        );

        mockMvc.perform(post(
                        "/api/v1/purchases/" + id + "/submit"
                ).with(requester("alice")))
                .andExpect(status().isOk());

        jdbc.update("""
                UPDATE purchase_request
                   SET approval_in_progress = TRUE,
                       approval_operation_id = ?,
                       approval_started_at = CURRENT_TIMESTAMP
                 WHERE id = ?
                """,
                UUID.randomUUID(),
                UUID.fromString(id)
        );

        mockMvc.perform(post(
                        "/api/v1/purchases/" + id + "/approve"
                ).with(manager()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPROVAL_IN_PROGRESS"));

        verify(
                budgetPort,
                times(0)
        ).checkBudget(any(Purchase.class), anyString());
    }

    @Test
    void failedBudgetCheckLeavesSubmittedPurchaseAndClearsReservation() throws Exception {
        String response = mockMvc.perform(post("/api/v1/purchases")
                        .with(requester("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey":"PR-BUDGET-FAIL",
                                  "title":"Laptop",
                                  "quantity":1,
                                  "price":100.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String id = com.jayway.jsonpath.JsonPath.read(
                response,
                "$.id"
        );

        mockMvc.perform(post(
                        "/api/v1/purchases/" + id + "/submit"
                ).with(requester("alice")))
                .andExpect(status().isOk());

        doThrow(new DownstreamUnavailable("test unavailable"))
                .when(budgetPort)
                .checkBudget(any(Purchase.class), anyString());

        mockMvc.perform(post(
                        "/api/v1/purchases/" + id + "/approve"
                ).with(manager()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BUDGET_UNAVAILABLE"));

        org.springframework.jdbc.core.RowMapper<Object[]> mapper =
                (rs, rowNum) -> new Object[]{
                        rs.getString("status"),
                        rs.getBoolean("manager_approved"),
                        rs.getBoolean("approval_in_progress")
                };

        Object[] state = jdbc.queryForObject(
                """
                SELECT status, manager_approved, approval_in_progress
                FROM purchase_request
                WHERE id = ?
                """,
                mapper,
                UUID.fromString(id)
        );

        org.junit.jupiter.api.Assertions.assertEquals("SUBMITTED", state[0]);
        org.junit.jupiter.api.Assertions.assertEquals(false, state[1]);
        org.junit.jupiter.api.Assertions.assertEquals(false, state[2]);
    }

    @Test
    void duplicateBusinessKeyReturnsConflict() throws Exception {
        String body = """
                {
                  "businessKey":"PR-DUPLICATE",
                  "title":"Keyboard",
                  "quantity":1,
                  "price":5000.00
                }
                """;

        mockMvc.perform(post("/api/v1/purchases")
                        .with(requester("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/purchases")
                        .with(requester("bob"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));
    }

    @Test
    void invalidRequestIsRejectedBeforePersistence() throws Exception {
        mockMvc.perform(post("/api/v1/purchases")
                        .with(requester("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "businessKey":"PR-BAD",
                                  "title":" ",
                                  "quantity":0,
                                  "price":-1.00
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"));
    }
}