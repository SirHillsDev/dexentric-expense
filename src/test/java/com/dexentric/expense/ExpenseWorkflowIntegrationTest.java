package com.dexentric.expense;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end test through the real HTTP layer, filters, service, and database.
 * A throwaway Postgres 16 container runs Flyway's migrations, including the demo users from V2.
 * Requires Docker to be running.
 */
@SpringBootTest(properties = {
        "jwt.secret=test-only-secret-0123456789abcdef-xyz",
        "expense.approval-threshold=500"
})
@AutoConfigureMockMvc
@Testcontainers
class ExpenseWorkflowIntegrationTest {

    // One Postgres container for all tests in this class. @ServiceConnection points the app at it.
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    private static final String DEMO_PASSWORD = "Password123!";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void employeeSubmitsExpenseItIsRoutedApprovedAndAudited() throws Exception {
        String employee = login("employee@example.com");
        String teamApprover = login("team.approver@example.com");

        // 1. Submit a valid expense. 120 is under the 500 threshold, so it routes to a team approver.
        String id = createExpense(employee, 120);
        assertThat(jdbc.queryForObject("select count(*) from expense_requests where id = ?",
                Integer.class, UUID.fromString(id))).isEqualTo(1);

        // 2. The team approver approves it.
        mvc.perform(post("/api/expenses/{id}/approve", id)
                        .header(AUTHORIZATION, bearer(teamApprover))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"Receipt matches\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        // 3. A second approval of the same expense is a conflict.
        mvc.perform(post("/api/expenses/{id}/approve", id)
                        .header(AUTHORIZATION, bearer(teamApprover)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Expense is already APPROVED"));

        // 4. The audit trail shows the three steps, oldest first.
        mvc.perform(get("/api/expenses/{id}/audit", id)
                        .header(AUTHORIZATION, bearer(employee)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].action", contains("SUBMITTED", "ROUTED", "APPROVED")));
    }

    @Test
    void invalidSubmissionIsRejectedWithFieldErrors() throws Exception {
        String employee = login("employee@example.com");

        // Every field is wrong: blank description, negative amount, unsupported currency, unknown category.
        mvc.perform(post("/api/expenses")
                        .header(AUTHORIZATION, bearer(employee))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"","amount":-5,"currency":"JPY","category":"FOOD"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[*].field",
                        containsInAnyOrder("description", "amount", "currency", "category")));
    }

    @Test
    void employeeCannotSeeAnotherEmployeesRequest() throws Exception {
        String owner = login("employee@example.com");
        String otherEmail = "other-" + UUID.randomUUID() + "@example.com";
        // A second employee, with the same demo password hash as the seeded employee.
        jdbc.update("insert into users (id, full_name, email, password_hash, role) "
                        + "select ?, 'Other Employee', ?, password_hash, 'EMPLOYEE' "
                        + "from users where email = 'employee@example.com'",
                UUID.randomUUID(), otherEmail);
        String other = login(otherEmail);

        String id = createExpense(owner, 80);

        // The other employee gets 404, not 403, so they cannot tell the request exists.
        mvc.perform(get("/api/expenses/{id}", id).header(AUTHORIZATION, bearer(other)))
                .andExpect(status().isNotFound());

        // And it does not appear in their list.
        String list = mvc.perform(get("/api/expenses").header(AUTHORIZATION, bearer(other)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(list).doesNotContain(id);
    }

    @Test
    void teamApproverCannotApproveSeniorRequestAndTheDenialIsAudited() throws Exception {
        String employee = login("employee@example.com");
        String teamApprover = login("team.approver@example.com");

        // 900 is above the threshold, so it needs a senior approver.
        String id = createExpense(employee, 900);

        mvc.perform(post("/api/expenses/{id}/approve", id).header(AUTHORIZATION, bearer(teamApprover)))
                .andExpect(status().isForbidden());

        // The request is still pending, and the denied attempt is recorded in the audit trail.
        mvc.perform(get("/api/expenses/{id}", id).header(AUTHORIZATION, bearer(employee)))
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"));
        mvc.perform(get("/api/expenses/{id}/audit", id).header(AUTHORIZATION, bearer(employee)))
                .andExpect(jsonPath("$[*].action", hasItem("APPROVAL_DENIED")));
    }

    @Test
    void retryWithSameKeyAndBodyReturnsTheOriginalAndCreatesNoDuplicate() throws Exception {
        String employee = login("employee@example.com");
        String description = "Retry dinner " + UUID.randomUUID();
        String body = expenseJson(description, 120);
        String key = UUID.randomUUID().toString();

        String first = mvc.perform(post("/api/expenses")
                        .header(AUTHORIZATION, bearer(employee))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(first, "$.id");

        // The retry gets 200 and the same id. Nothing new is stored.
        mvc.perform(post("/api/expenses")
                        .header(AUTHORIZATION, bearer(employee))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(firstId));

        assertThat(jdbc.queryForObject("select count(*) from expense_requests where description = ?",
                Integer.class, description)).isEqualTo(1);
    }

    @Test
    void sameKeyWithDifferentBodyIsConflict() throws Exception {
        String employee = login("employee@example.com");
        String key = UUID.randomUUID().toString();
        mvc.perform(post("/api/expenses")
                        .header(AUTHORIZATION, bearer(employee))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expenseJson("Hotel " + UUID.randomUUID(), 300)))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/expenses")
                        .header(AUTHORIZATION, bearer(employee))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expenseJson("A different expense " + UUID.randomUUID(), 300)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Idempotency-Key was already used with a different request"));
    }

    @Test
    void submissionsWithoutAKeyCreateSeparateRows() throws Exception {
        String employee = login("employee@example.com");
        String description = "No key " + UUID.randomUUID();
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/expenses")
                            .header(AUTHORIZATION, bearer(employee))
                            .contentType(MediaType.APPLICATION_JSON).content(expenseJson(description, 50)))
                    .andExpect(status().isCreated());
        }

        assertThat(jdbc.queryForObject("select count(*) from expense_requests where description = ?",
                Integer.class, description)).isEqualTo(2);
    }

    @Test
    void agentToolRetryWithSameKeyCreatesOneRow() throws Exception {
        String employee = login("employee@example.com");
        String description = "Agent retry " + UUID.randomUUID();
        String key = UUID.randomUUID().toString();
        String arguments = """
                {"arguments":{"description":"%s","amount":45,"currency":"USD","category":"OTHER","idempotency_key":"%s"}}
                """.formatted(description, key);

        String firstId = null;
        for (int i = 0; i < 2; i++) {
            String body = mvc.perform(post("/api/agent/tools/create_expense_request/invoke")
                            .header(AUTHORIZATION, bearer(employee))
                            .contentType(MediaType.APPLICATION_JSON).content(arguments))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            String id = JsonPath.read(body, "$.result.id");
            if (firstId == null) {
                firstId = id;
            }
            assertThat(id).isEqualTo(firstId);
        }

        assertThat(jdbc.queryForObject("select count(*) from expense_requests where description = ?",
                Integer.class, description)).isEqualTo(1);
    }

    // --- helpers: keep each test focused on the story it tells ---

    private static String expenseJson(String description, int amount) {
        return """
                {"description":"%s","amount":%d,"currency":"USD","category":"MEALS"}
                """.formatted(description, amount);
    }

    private String login(String email) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, DEMO_PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    // Submits a valid USD expense of the given amount and returns its id.
    private String createExpense(String token, int amount) throws Exception {
        String body = mvc.perform(post("/api/expenses")
                        .header(AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"Client lunch","amount":%d,"currency":"USD","category":"MEALS"}
                                """.formatted(amount)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
