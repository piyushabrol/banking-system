package com.banking.banking_system.web;

import com.banking.banking_system.entity.Customer;
import com.banking.banking_system.repository.CustomerRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
public class WebApiAndFrontendTest {

    private static final String ADMIN_EMAIL = "admin@corebank.com";
    private static final String ADMIN_PASSWORD = "Admin@123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    // ---------- helpers ----------

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private MockHttpServletRequestBuilder withAuth(MockHttpServletRequestBuilder builder, String token) {
        return builder.header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON);
    }

    private String adminToken() throws Exception {
        String body = mockMvc.perform(post("/api/auth/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(ADMIN_EMAIL, ADMIN_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private String registerCustomer(String name, String email, String password) throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"%s\",\"email\":\"%s\",\"password\":\"%s\"}"
                                .formatted(name, email, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.customer.passwordHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        return body;
    }

    private String createAccountAs(String token, String accountNumber, long customerId, double balance)
            throws Exception {
        return mockMvc.perform(withAuth(post("/api/accounts"), token)
                        .content("""
                                {
                                  "accountNumber": "%s",
                                  "balance": %s,
                                  "status": "ACTIVE",
                                  "customer": { "id": %d }
                                }
                                """.formatted(accountNumber, balance, customerId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    // ---------- tests ----------

    @Test
    void staticFrontendAssetsAreServed() throws Exception {
        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<title>Banking System</title>")))
                .andExpect(content().string(containsString("<div id=\"root\"></div>")));
    }

    @Test
    void protectedApisRejectMissingOrInvalidJwt() throws Exception {
        mockMvc.perform(get("/api/accounts/my")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/accounts/my").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/transactions/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"wrong-password\"}".formatted(ADMIN_EMAIL)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerRegisterLoginAndOwnershipRules() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String emailA = "alice_" + suffix + "@bankdemo.com";
        String emailB = "bob_" + suffix + "@bankdemo.com";

        String bodyA = registerCustomer("Alice " + suffix, emailA, "Secret@123");
        String bodyB = registerCustomer("Bob " + suffix, emailB, "Secret@456");
        long idA = ((Number) JsonPath.read(bodyA, "$.customer.id")).longValue();
        long idB = ((Number) JsonPath.read(bodyB, "$.customer.id")).longValue();
        String tokenA = JsonPath.read(bodyA, "$.token");
        String tokenB = JsonPath.read(bodyB, "$.token");

        // duplicate email + short password are rejected
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Dup\",\"email\":\"%s\",\"password\":\"Secret@123\"}".formatted(emailA)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Short\",\"email\":\"short_%s@bankdemo.com\",\"password\":\"123\"}"
                                .formatted(suffix)))
                .andExpect(status().isBadRequest());

        // login: correct vs wrong password
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"Secret@123\"}".formatted(emailA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.customer.email").value(emailA));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"WRONG\"}".formatted(emailA)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(withAuth(get("/api/auth/me"), tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.customer.id").value(idA));

        // each customer opens an account only for themselves
        String accA = "ALC_" + suffix;
        String accB = "BOB_" + suffix;
        createAccountAs(tokenA, accA, idA, 5000.00);
        createAccountAs(tokenB, accB, idB, 1000.00);
        mockMvc.perform(withAuth(post("/api/accounts"), tokenA)
                        .content("""
                                { "accountNumber": "HACK_%s", "balance": 1, "status": "ACTIVE",
                                  "customer": { "id": %d } }
                                """.formatted(suffix, idB)))
                .andExpect(status().isForbidden());

        // A sees only own accounts; recipients list hides balances
        mockMvc.perform(withAuth(get("/api/accounts/my"), tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].accountNumber").value(accA));
        mockMvc.perform(withAuth(get("/api/accounts/recipients"), tokenA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(accB)))
                .andExpect(content().string(not(containsString("balance"))));

        // A can operate on own account but not on B's
        mockMvc.perform(withAuth(post("/api/accounts/{a}/deposit", accA), tokenA)
                        .content("{\"amount\": 100}"))
                .andExpect(status().isOk());
        mockMvc.perform(withAuth(post("/api/accounts/{a}/deposit", accB), tokenA)
                        .content("{\"amount\": 100}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(withAuth(post("/api/accounts/{a}/withdraw", accB), tokenA)
                        .content("{\"amount\": 100}"))
                .andExpect(status().isForbidden());

        // A sends money to B's account; but cannot debit B's account
        String txId = "JWT_TX_" + suffix;
        mockMvc.perform(withAuth(post("/api/transactions/transfer"), tokenA)
                        .content("""
                                { "transactionId": "%s", "fromAccountNumber": "%s",
                                  "toAccountNumber": "%s", "amount": 250 }
                                """.formatted(txId, accA, accB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
        mockMvc.perform(withAuth(post("/api/transactions/transfer"), tokenA)
                        .content("""
                                { "transactionId": "STEAL_%s", "fromAccountNumber": "%s",
                                  "toAccountNumber": "%s", "amount": 10 }
                                """.formatted(suffix, accB, accA)))
                .andExpect(status().isForbidden());

        // own history OK, other customer's history forbidden
        mockMvc.perform(withAuth(get("/api/reports/customer-history/{id}", idA), tokenA))
                .andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/reports/customer-history/{id}", idB), tokenA))
                .andExpect(status().isForbidden());
        mockMvc.perform(withAuth(get("/api/reports/customer-failed/{id}", idB), tokenA))
                .andExpect(status().isForbidden());

        // customers cannot use admin endpoints
        mockMvc.perform(withAuth(get("/api/accounts"), tokenA)).andExpect(status().isForbidden());
        mockMvc.perform(withAuth(get("/api/customers"), tokenA)).andExpect(status().isForbidden());
        mockMvc.perform(withAuth(get("/api/audit"), tokenA)).andExpect(status().isForbidden());
        mockMvc.perform(withAuth(get("/api/reports/top-accounts"), tokenA)).andExpect(status().isForbidden());
        mockMvc.perform(withAuth(post("/api/auth/admin/customers/{id}/password", idB), tokenA)
                        .content("{\"password\":\"Hacked@123\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanSetPasswordForLegacyCustomerWithoutPassword() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        Customer legacy = new Customer();
        legacy.setName("Legacy " + suffix);
        legacy.setEmail("legacy_" + suffix + "@bankdemo.com");
        legacy = customerRepository.save(legacy);

        // no password yet -> cannot login
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"Anything@1\"}".formatted(legacy.getEmail())))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(containsString("Password not set")));

        String admin = adminToken();
        mockMvc.perform(withAuth(post("/api/auth/admin/customers/{id}/password", legacy.getId()), admin)
                        .content("{\"password\":\"Legacy@123\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"Legacy@123\"}".formatted(legacy.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void fullBankingApiAndReportsWorkEndToEnd() throws Exception {
        String admin = adminToken();
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        Customer customer = new Customer();
        customer.setName("Web User " + suffix);
        customer.setEmail("web_" + suffix + "@bankdemo.com");
        customer = customerRepository.save(customer);

        String acc1 = "WEB1_" + suffix;
        String acc2 = "WEB2_" + suffix;

        mockMvc.perform(withAuth(post("/api/accounts"), admin)
                        .content("""
                                {
                                  "accountNumber": "%s",
                                  "balance": 10000.00,
                                  "status": "ACTIVE",
                                  "customer": { "id": %d }
                                }
                                """.formatted(acc1, customer.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountNumber").value(acc1));

        mockMvc.perform(withAuth(post("/api/accounts"), admin)
                        .content("""
                                {
                                  "accountNumber": "%s",
                                  "balance": 2000.00,
                                  "status": "ACTIVE",
                                  "customer": { "id": %d }
                                }
                                """.formatted(acc2, customer.getId())))
                .andExpect(status().isOk());

        // Deposit, withdraw, transfer, and idempotent replay
        mockMvc.perform(withAuth(post("/api/accounts/{acc}/deposit", acc1), admin)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(10500.00));

        mockMvc.perform(withAuth(post("/api/accounts/{acc}/withdraw", acc1), admin)
                        .content("{\"amount\": 250.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(10250.00));

        String txId = "WEB_TX_" + suffix;
        String transferJson = """
                {
                  "transactionId": "%s",
                  "fromAccountNumber": "%s",
                  "toAccountNumber": "%s",
                  "amount": 1000.00
                }
                """.formatted(txId, acc1, acc2);

        mockMvc.perform(withAuth(post("/api/transactions/transfer"), admin).content(transferJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value(txId))
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        // Failure mapping (400 insufficient balance, 404 account not found)
        mockMvc.perform(withAuth(post("/api/accounts/{acc}/withdraw", acc2), admin)
                        .content("{\"amount\": 999999.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string("Insufficient balance"));

        mockMvc.perform(withAuth(post("/api/accounts/NO_SUCH_ACC/deposit"), admin)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isNotFound())
                .andExpect(content().string("Account not found"));

        // Toggle status
        mockMvc.perform(withAuth(patch("/api/accounts/{acc}/status", acc2), admin)
                        .content("{\"status\": \"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        // Read endpoints and all 5 SQL reports (admin)
        mockMvc.perform(withAuth(get("/api/customers"), admin)).andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/accounts"), admin)).andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/transactions"), admin)).andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/audit"), admin)).andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/failed-transactions"), admin)).andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/reports/summary"), admin)).andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/reports/top-accounts"), admin)).andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/reports/failed-by-reason"), admin)).andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/reports/daily-volume"), admin)).andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/reports/active-accounts"), admin).param("minTransactions", "0"))
                .andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/reports/customer-history/{id}", customer.getId()), admin))
                .andExpect(status().isOk());
        mockMvc.perform(withAuth(get("/api/reports/customer-failed/{id}", customer.getId()), admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].errorCategory").value("INSUFFICIENT_BALANCE"));

        // Verify UI multi-worker benchmark API end-to-end (small sample for fast test run)
        mockMvc.perform(withAuth(post("/api/reports/benchmark/start"), admin)
                        .content("{\"transactionsPerWorker\": 20, \"workers\": [1, 5], \"autoCleanup\": false}"))
                .andExpect(status().isOk());

        // Poll until the background 20-txn benchmark completes
        for (int attempt = 0; attempt < 30; attempt++) {
            String benchBody = mockMvc.perform(withAuth(get("/api/reports/benchmark/status"), admin))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            String benchState = JsonPath.read(benchBody, "$.state");
            if ("COMPLETED".equals(benchState)) {
                int completedConfigs = JsonPath.read(benchBody, "$.results.length()");
                org.junit.jupiter.api.Assertions.assertEquals(2, completedConfigs);
                break;
            }
            Thread.sleep(200);
        }

        // Verify benchmark DB bundle cleanup endpoint removes temporary rows while keeping graphs
        mockMvc.perform(withAuth(delete("/api/reports/benchmark/cleanup"), admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.snapshot.benchmarkRecordsInDb").value(0))
                .andExpect(jsonPath("$.snapshot.results.length()").value(2));
    }
}
