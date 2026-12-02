package com.banking.banking_system.controller;

import com.banking.banking_system.dto.AccountStatusRequest;
import com.banking.banking_system.dto.DepositRequest;
import com.banking.banking_system.dto.WithdrawalRequest;
import com.banking.banking_system.entity.Account;
import com.banking.banking_system.exception.ForbiddenException;
import com.banking.banking_system.security.AuthPrincipal;
import com.banking.banking_system.security.CurrentUser;
import com.banking.banking_system.service.AccountService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    /** Minimal public view used to pick a transfer recipient (no balances exposed). */
    public record RecipientView(String accountNumber, String customerName) {
    }

    private final AccountService accountService;
    private final CurrentUser currentUser;

    public AccountController(AccountService accountService, CurrentUser currentUser) {
        this.accountService = accountService;
        this.currentUser = currentUser;
    }

    /** Admin only (enforced by JwtAuthInterceptor). */
    @GetMapping
    public List<Account> getAllAccounts() {
        return accountService.getAllAccounts();
    }

    /** Accounts owned by the logged-in customer. */
    @GetMapping("/my")
    public List<Account> getMyAccounts() {
        AuthPrincipal principal = currentUser.get();
        if (principal.isAdmin()) {
            return accountService.getAllAccounts();
        }
        return accountService.getAccountsByCustomerId(principal.customerId());
    }

    /** ACTIVE accounts a customer can send money to (account number + owner name only). */
    @GetMapping("/recipients")
    public List<RecipientView> getRecipients() {
        return accountService.getAllAccounts().stream()
                .filter(a -> "ACTIVE".equals(a.getStatus()))
                .filter(a -> a.getCustomer() == null
                        || a.getCustomer().getEmail() == null
                        || !a.getCustomer().getEmail().endsWith("@benchmark.local"))
                .map(a -> new RecipientView(
                        a.getAccountNumber(),
                        a.getCustomer() != null ? a.getCustomer().getName() : "Customer"))
                .toList();
    }

    @PostMapping
    public Account createAccount(@RequestBody Account account) {
        AuthPrincipal principal = currentUser.get();
        if (!principal.isAdmin()) {
            Long ownerId = account.getCustomer() != null ? account.getCustomer().getId() : null;
            if (ownerId == null || !ownerId.equals(principal.customerId())) {
                throw new ForbiddenException("You can only open accounts for yourself");
            }
        }
        return accountService.createAccount(account);
    }

    @PostMapping("/{accountNumber}/deposit")
    public Account depositMoney(
            @PathVariable String accountNumber,
            @RequestBody DepositRequest request) {

        currentUser.requireAccountAccess(accountNumber);
        return accountService.depositMoney(accountNumber, request.getAmount());
    }

    @PostMapping("/{accountNumber}/withdraw")
    public Account withdrawMoney(
            @PathVariable String accountNumber,
            @RequestBody WithdrawalRequest request) {

        currentUser.requireAccountAccess(accountNumber);
        return accountService.withdrawMoney(
                accountNumber,
                request.getAmount());
    }

    @PatchMapping("/{accountNumber}/status")
    public Account updateStatus(
            @PathVariable String accountNumber,
            @RequestBody AccountStatusRequest request) {

        currentUser.requireAccountAccess(accountNumber);
        return accountService.updateAccountStatus(accountNumber, request.getStatus());
    }
}
