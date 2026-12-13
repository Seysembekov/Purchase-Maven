package budget;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.budget.max-amount=1000.00")
@AutoConfigureMockMvc
class BudgetControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void acceptsPurchaseWithinBudget() throws Exception {
        mockMvc.perform(post("/api/v1/budget/check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "test-correlation")
                        .content("""
                                {
                                  "purchaseId": "purchase-1",
                                  "businessKey": "REQ-1001",
                                  "amount": 750.00,
                                  "correlationId": "test-correlation"
                                }
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsPurchaseAboveBudget() throws Exception {
        mockMvc.perform(post("/api/v1/budget/check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "test-correlation")
                        .content("""
                                {
                                  "purchaseId": "purchase-2",
                                  "businessKey": "REQ-1002",
                                  "amount": 1000.01,
                                  "correlationId": "test-correlation"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void rejectsInvalidRequest() throws Exception {
        mockMvc.perform(post("/api/v1/budget/check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "test-correlation")
                        .content("""
                                {
                                  "purchaseId": "",
                                  "businessKey": "REQ-1003",
                                  "amount": 0,
                                  "correlationId": "test-correlation"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }
}
