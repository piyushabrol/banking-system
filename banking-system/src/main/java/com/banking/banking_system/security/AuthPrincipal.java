package com.banking.banking_system.security;

/**
 * Identity extracted from a verified JWT.
 *
 * @param role       "ADMIN" or "CUSTOMER"
 * @param subject    login email
 * @param customerId database id of the customer (null for ADMIN)
 */
public record AuthPrincipal(String role, String subject, Long customerId) {

    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_CUSTOMER = "CUSTOMER";

    public boolean isAdmin() {
        return ROLE_ADMIN.equals(role);
    }
}
