package com.banking.banking_system.security;

import com.banking.banking_system.exception.UnauthorizedException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/** Issues and verifies HS256-signed JWT access tokens. */
@Component
public class JwtService {

    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_CUSTOMER_ID = "customerId";

    private final SecretKey key;
    private final long expirationMinutes;

    public JwtService(
            @Value("${app.jwt.secret:CoreBank-Dev-Only-Secret-Change-Me-0123456789-ABCDEF}") String secret,
            @Value("${app.jwt.expiration-minutes:60}") long expirationMinutes) {
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 characters for HS256");
        }
        this.key = Keys.hmacShaKeyFor(secretBytes);
        this.expirationMinutes = expirationMinutes;
    }

    public String generateToken(String subject, String role, Long customerId) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMinutes * 60_000L);

        var builder = Jwts.builder()
                .subject(subject)
                .claim(CLAIM_ROLE, role)
                .issuedAt(now)
                .expiration(expiry);
        if (customerId != null) {
            builder.claim(CLAIM_CUSTOMER_ID, customerId);
        }
        return builder.signWith(key).compact();
    }

    public AuthPrincipal verify(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String role = claims.get(CLAIM_ROLE, String.class);
            Number customerId = claims.get(CLAIM_CUSTOMER_ID, Number.class);
            if (role == null) {
                throw new UnauthorizedException("Invalid token");
            }
            return new AuthPrincipal(
                    role,
                    claims.getSubject(),
                    customerId == null ? null : customerId.longValue());
        } catch (JwtException | IllegalArgumentException ex) {
            throw new UnauthorizedException("Invalid or expired token. Please login again.");
        }
    }

    public long getExpirationMinutes() {
        return expirationMinutes;
    }
}
