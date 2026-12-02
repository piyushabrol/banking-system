package com.banking.banking_system.security;

import com.banking.banking_system.entity.Account;
import com.banking.banking_system.exception.ForbiddenException;
import com.banking.banking_system.exception.UnauthorizedException;
import com.banking.banking_system.repository.AccountRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Optional;

/** Access to the authenticated principal plus resource-ownership checks. */
@Component
public class CurrentUser {

    private final AccountRepository accountRepository;

    public CurrentUser(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    public AuthPrincipal get() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            HttpServletRequest request = servletAttributes.getRequest();
            Object principal = request.getAttribute(JwtAuthInterceptor.PRINCIPAL_ATTRIBUTE);
            if (principal instanceof AuthPrincipal authPrincipal) {
                return authPrincipal;
            }
        }
        throw new UnauthorizedException("Authentication required. Please login.");
    }

    /** Customer may only act on their own customerId; admin may act on any. */
    public void requireCustomerAccess(Long customerId) {
        AuthPrincipal principal = get();
        if (principal.isAdmin()) {
            return;
        }
        if (customerId == null || !customerId.equals(principal.customerId())) {
            throw new ForbiddenException("You can only access your own data");
        }
    }

    /**
     * Customer may only act on accounts they own; admin on any. If the account does
     * not exist the check is skipped so the service layer reports AccountNotFound
     * (and audits it) exactly as before.
     */
    public void requireAccountAccess(String accountNumber) {
        AuthPrincipal principal = get();
        if (principal.isAdmin()) {
            return;
        }
        Optional<Account> account = accountRepository.findByAccountNumber(accountNumber);
        if (account.isEmpty()) {
            return;
        }
        Long ownerId = account.get().getCustomer() != null ? account.get().getCustomer().getId() : null;
        if (ownerId == null || !ownerId.equals(principal.customerId())) {
            throw new ForbiddenException("You can only operate on your own accounts");
        }
    }
}
