
package com.banking.banking_system.controller;

import com.banking.banking_system.entity.Transaction;
import com.banking.banking_system.security.CurrentUser;
import com.banking.banking_system.service.TransactionService;
import com.banking.banking_system.dto.TransferRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionService transactionService;
    private final CurrentUser currentUser;

    public TransactionController(TransactionService transactionService, CurrentUser currentUser) {
        this.transactionService = transactionService;
        this.currentUser = currentUser;
    }

    /** Admin only (enforced by JwtAuthInterceptor). */
    @GetMapping
    public List<Transaction> getAllTransactions() {
        return transactionService.getAllTransactions();
    }

    @PostMapping("/transfer")
    public Transaction transferMoney(@RequestBody TransferRequest request) {

        // Customers may only debit accounts they own; admin may transfer from any account
        currentUser.requireAccountAccess(request.getFromAccountNumber());

        try {
            return transactionService.transferMoney(request);

        } catch (DataIntegrityViolationException e) {

            Optional<Transaction> existingTransaction =
                    transactionService.getTransactionByTransactionId(
                            request.getTransactionId()
                    );

            if (existingTransaction.isPresent()) {
                return existingTransaction.get();
            }

            throw e;
        }
    }

    @GetMapping("/account/{accountNumber}")
    public List<Transaction> getTransactionsByAccountNumber(
            @PathVariable String accountNumber) {

        currentUser.requireAccountAccess(accountNumber);
        return transactionService.getTransactionsByAccountNumber(accountNumber);
    }
}
