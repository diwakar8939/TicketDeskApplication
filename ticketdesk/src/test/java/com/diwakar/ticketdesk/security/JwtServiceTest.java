package com.diwakar.ticketdesk.security;

import com.diwakar.ticketdesk.entity.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// A plain unit test: no Spring, no database. We just create the object and call its methods.
class JwtServiceTest {

    private static final String SECRET = "test-secret-key-that-is-at-least-32-characters-long";

    private final JwtService jwtService = new JwtService(SECRET, 3600000);

    @Test
    void generatedTokenContainsEmailAndRole() {
        String token = jwtService.generateToken("user@example.com", Role.AGENT);

        assertEquals("user@example.com", jwtService.extractEmail(token));
        assertEquals("AGENT", jwtService.extractRole(token));
    }

    @Test
    void freshTokenIsValid() {
        String token = jwtService.generateToken("user@example.com", Role.CUSTOMER);

        assertTrue(jwtService.isTokenValid(token));
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        JwtService otherService = new JwtService("another-secret-key-that-is-also-long-enough-123", 3600000);
        String fakeToken = otherService.generateToken("user@example.com", Role.ADMIN);

        assertFalse(jwtService.isTokenValid(fakeToken));
    }

    @Test
    void expiredTokenIsRejected() {
        // A negative expiration time means the token is already expired when it is created
        JwtService shortLivedService = new JwtService(SECRET, -1000);
        String expiredToken = shortLivedService.generateToken("user@example.com", Role.CUSTOMER);

        assertFalse(jwtService.isTokenValid(expiredToken));
    }

    @Test
    void randomTextIsRejected() {
        assertFalse(jwtService.isTokenValid("this-is-not-a-token"));
    }
}
