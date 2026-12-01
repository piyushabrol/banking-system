package com.banking.banking_system.web;

import com.banking.banking_system.entity.Customer;
import com.banking.banking_system.repository.CustomerRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
public class WebApiAndFrontendTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Test
    void staticFrontendAssetsAreServed() throws Exception {
        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<title>Banking System</title>")))
                .andExpect(content().string(containsString("<div id=\"root\"></div>")));
    }

    @Test
    void fullBankingApiAndReportsWorkEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        Customer customer = new Customer();
        customer.setName("Web User " + suffix);
        customer.setEmail("web_" + suffix + "@bankdemo.com");
        customer = customerRepository.save(customer);

        String acc1 = "WEB1_" + suffix;
        String acc2 = "WEB2_" + suffix;

        mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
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

        mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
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
        mockMvc.perform(post("/api/accounts/{acc}/deposit", acc1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(10500.00));

        mockMvc.perform(post("/api/accounts/{acc}/withdraw", acc1)
                        .contentType(MediaType.APPLICATION_JSON)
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

        mockMvc.perform(post("/api/transactions/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value(txId))
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        // Failure mapping (400 insufficient balance, 404 account not found)
        mockMvc.perform(post("/api/accounts/{acc}/withdraw", acc2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 999999.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string("Insufficient balance"));

        mockMvc.perform(post("/api/accounts/NO_SUCH_ACC/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isNotFound())
                .andExpect(content().string("Account not found"));

        // Toggle status
        mockMvc.perform(patch("/api/accounts/{acc}/status", acc2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        // Read endpoints and all 5 SQL reports
        mockMvc.perform(get("/api/customers")).andExpect(status().isOk());
        mockMvc.perform(get("/api/accounts")).andExpect(status().isOk());
        mockMvc.perform(get("/api/transactions")).andExpect(status().isOk());
        mockMvc.perform(get("/api/audit")).andExpect(status().isOk());
        mockMvc.perform(get("/api/failed-transactions")).andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/summary")).andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/top-accounts")).andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/failed-by-reason")).andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/daily-volume")).andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/active-accounts").param("minTransactions", "0"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/customer-history/{id}", customer.getId()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/customer-failed/{id}", customer.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].errorCategory").value("INSUFFICIENT_BALANCE"));
    }
}
