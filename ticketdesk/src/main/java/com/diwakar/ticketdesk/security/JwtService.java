package com.diwakar.ticketdesk.security;

import com.diwakar.ticketdesk.entity.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

// This class creates login tokens (JWT) and reads them back.
@Service
public class JwtService {

    private final SecretKey key;
    private final long expirationMs;

    // @Value reads the values we wrote in application.properties
    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.expiration-ms}") long expirationMs) {
        // Turn our secret text into a signing key
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    // Creates a token that contains the email, the role, the issue time and the expiry time
    public String generateToken(String email, Role role) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
                .subject(email)                  // who the token belongs to
                .claim("role", role.name())      // extra info: CUSTOMER, AGENT or ADMIN
                .issuedAt(now)
                .expiration(expiry)
                .signWith(key)                   // the signature stops anyone from changing the token
                .compact();
    }

    // Reads the token. This fails if the token is fake, changed, or expired.
    private Claims readToken(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String extractEmail(String token) {
        return readToken(token).getSubject();
    }

    public String extractRole(String token) {
        return readToken(token).get("role", String.class);
    }

    // true = token is real and not expired, false = anything else
    public boolean isTokenValid(String token) {
        try {
            readToken(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
}
