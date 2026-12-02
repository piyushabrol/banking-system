package com.banking.banking_system.controller;

import com.banking.banking_system.entity.Customer;
import com.banking.banking_system.exception.AccountNotFoundException;
import com.banking.banking_system.exception.UnauthorizedException;
import com.banking.banking_system.logging.StructuredLogger;
import com.banking.banking_system.repository.CustomerRepository;
import com.banking.banking_system.security.AuthPrincipal;
import com.banking.banking_system.security.CurrentUser;
import com.banking.banking_system.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final int MIN_PASSWORD_LENGTH = 6;

    public record RegisterRequest(String name, String email, String password) {
    }

    public record LoginRequest(String email, String password) {
    }

    public record PasswordRequest(String password) {
    }

    public record AuthResponse(String token, String role, Customer customer, long expiresInMinutes) {
    }

    private final CustomerRepository customerRepository;
    private final JwtService jwtService;
    private final CurrentUser currentUser;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private final String adminEmail;
    private final String adminPassword;

    public AuthController(
            CustomerRepository customerRepository,
            JwtService jwtService,
            CurrentUser currentUser,
            @Value("${app.admin.email:admin@corebank.com}") String adminEmail,
            @Value("${app.admin.password:Admin@123}") String adminPassword) {
        this.customerRepository = customerRepository;
        this.jwtService = jwtService;
        this.currentUser = currentUser;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
    }

    @PostMapping("/register")
    public AuthResponse register(@RequestBody RegisterRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        String email = request.email() == null ? "" : request.email().trim().toLowerCase();
        validateNewPassword(request.password());

        if (name.isEmpty()) {
            throw new IllegalArgumentException("Name is required");
        }
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            throw new IllegalArgumentException("A valid email is required");
        }
        if (customerRepository.findByEmailIgnoreCase(email).isPresent()) {
            throw new IllegalArgumentException("Email is already registered");
        }

        Customer customer = new Customer();
        customer.setName(name);
        customer.setEmail(email);
        customer.setPasswordHash(passwordEncoder.encode(request.password()));
        customer = customerRepository.save(customer);

        logAuth("REGISTER", "SUCCESS", email, null);
        return customerResponse(customer);
    }

    @PostMapping("/login")
    public AuthResponse login(@RequestBody LoginRequest request) {
        String email = request.email() == null ? "" : request.email().trim();
        String password = request.password() == null ? "" : request.password();

        Customer customer = customerRepository.findByEmailIgnoreCase(email).orElse(null);
        if (customer == null) {
            logAuth("LOGIN", "FAILED", email, "AUTH_FAILED");
            throw new UnauthorizedException("Invalid email or password");
        }
        if (customer.getPasswordHash() == null) {
            logAuth("LOGIN", "FAILED", email, "PASSWORD_NOT_SET");
            throw new UnauthorizedException("Password not set for this account. Ask the admin to set a password.");
        }
        if (!passwordEncoder.matches(password, customer.getPasswordHash())) {
            logAuth("LOGIN", "FAILED", email, "AUTH_FAILED");
            throw new UnauthorizedException("Invalid email or password");
        }

        logAuth("LOGIN", "SUCCESS", email, null);
        return customerResponse(customer);
    }

    @PostMapping("/admin/login")
    public AuthResponse adminLogin(@RequestBody LoginRequest request) {
        String email = request.email() == null ? "" : request.email().trim();
        String password = request.password() == null ? "" : request.password();

        boolean valid = constantTimeEquals(email.toLowerCase(), adminEmail.toLowerCase())
                & constantTimeEquals(password, adminPassword);
        if (!valid) {
            logAuth("ADMIN_LOGIN", "FAILED", email, "AUTH_FAILED");
            throw new UnauthorizedException("Invalid admin email or password");
        }

        logAuth("ADMIN_LOGIN", "SUCCESS", email, null);
        String token = jwtService.generateToken(adminEmail, AuthPrincipal.ROLE_ADMIN, null);
        return new AuthResponse(token, AuthPrincipal.ROLE_ADMIN, null, jwtService.getExpirationMinutes());
    }

    @GetMapping("/me")
    public Map<String, Object> me() {
        AuthPrincipal principal = currentUser.get();
        if (principal.isAdmin()) {
            return Map.of("role", principal.role(), "email", principal.subject());
        }
        Customer customer = customerRepository.findById(principal.customerId())
                .orElseThrow(() -> new UnauthorizedException("Account no longer exists. Please login again."));
        return Map.of("role", principal.role(), "email", principal.subject(), "customer", customer);
    }

    /** Admin-only (enforced by JwtAuthInterceptor): set or reset a customer's password. */
    @PostMapping("/admin/customers/{customerId}/password")
    public Map<String, String> setCustomerPassword(
            @PathVariable Long customerId,
            @RequestBody PasswordRequest request) {

        validateNewPassword(request.password());
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new AccountNotFoundException("Customer not found"));
        customer.setPasswordHash(passwordEncoder.encode(request.password()));
        customerRepository.save(customer);

        logAuth("PASSWORD_RESET", "SUCCESS", customer.getEmail(), null);
        return Map.of("message", "Password updated for " + customer.getEmail());
    }

    private AuthResponse customerResponse(Customer customer) {
        String token = jwtService.generateToken(
                customer.getEmail(), AuthPrincipal.ROLE_CUSTOMER, customer.getId());
        return new AuthResponse(token, AuthPrincipal.ROLE_CUSTOMER, customer, jwtService.getExpirationMinutes());
    }

    private void validateNewPassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
    }

    private boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }

    private void logAuth(String operation, String result, String email, String errorCategory) {
        var event = StructuredLogger.event(log)
                .operation(operation)
                .account(email)
                .result(result);
        if (errorCategory != null) {
            event.errorCategory(errorCategory).warn(operation + " failed for " + email);
        } else {
            event.info(operation + " successful for " + email);
        }
    }
}
