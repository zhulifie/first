package com.example.excelexport.infrastructure.security;

import com.example.excelexport.domain.auth.AuthenticatedUser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class JwtTokenServiceTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    public void issuedTokenVerifiesBackToSameUser() {
        JwtTokenService service = new JwtTokenService(SECRET, 3600L);

        String token = service.issue(new AuthenticatedUser(42L, "alice"));
        Optional<AuthenticatedUser> verified = service.verify(token);

        assertTrue(verified.isPresent());
        assertEquals(Long.valueOf(42L), verified.get().getId());
        assertEquals("alice", verified.get().getUsername());
        assertEquals(3600L, service.expirationSeconds());
    }

    @Test
    public void usernameWithQuotesAndBackslashesRoundTrips() {
        JwtTokenService service = new JwtTokenService(SECRET, 3600L);
        String tricky = "a\"b\\c\nd";

        String token = service.issue(new AuthenticatedUser(7L, tricky));
        Optional<AuthenticatedUser> verified = service.verify(token);

        assertTrue(verified.isPresent());
        assertEquals(tricky, verified.get().getUsername());
    }

    @Test
    public void tamperedSignatureFailsVerification() {
        JwtTokenService service = new JwtTokenService(SECRET, 3600L);
        String token = service.issue(new AuthenticatedUser(42L, "alice"));

        int signatureStart = token.lastIndexOf('.') + 1;
        char first = token.charAt(signatureStart);
        char flipped = first == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, signatureStart) + flipped
                + token.substring(signatureStart + 1);

        assertFalse(service.verify(tampered).isPresent());
    }

    @Test
    public void tokenSignedWithDifferentSecretFailsVerification() {
        JwtTokenService issuer = new JwtTokenService(SECRET, 3600L);
        JwtTokenService other = new JwtTokenService(
                "fedcba9876543210fedcba9876543210", 3600L);

        String token = issuer.issue(new AuthenticatedUser(42L, "alice"));

        assertFalse(other.verify(token).isPresent());
    }

    @Test
    public void expiredTokenFailsVerification() {
        JwtTokenService service = new JwtTokenService(SECRET, -60L);

        String token = service.issue(new AuthenticatedUser(42L, "alice"));

        assertFalse(service.verify(token).isPresent());
    }

    @Test
    public void malformedTokensFailVerification() {
        JwtTokenService service = new JwtTokenService(SECRET, 3600L);

        assertFalse(service.verify(null).isPresent());
        assertFalse(service.verify("").isPresent());
        assertFalse(service.verify("not-a-jwt").isPresent());
        assertFalse(service.verify("a.b").isPresent());
        assertFalse(service.verify("a.b.c.d").isPresent());
    }

    @Test
    public void tooShortOrMissingSecretFailsConstruction() {
        assertThrows(IllegalStateException.class,
                () -> new JwtTokenService("too-short", 3600L));
        assertThrows(IllegalStateException.class,
                () -> new JwtTokenService("", 3600L));
        assertThrows(IllegalStateException.class,
                () -> new JwtTokenService(null, 3600L));
    }

    @Test
    public void algNoneHeaderFailsVerification() {
        JwtTokenService service = new JwtTokenService(SECRET, 3600L);
        String token = service.issue(new AuthenticatedUser(42L, "alice"));
        String[] parts = token.split("\\.", -1);
        String noneHeader = Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        assertFalse(service.verify(noneHeader + "." + parts[1] + "." + parts[2]).isPresent());
        assertFalse(service.verify(noneHeader + "." + parts[1] + ".").isPresent());
    }

    @Test
    public void nonPositiveSubjectFailsVerification() {
        JwtTokenService service = new JwtTokenService(SECRET, 3600L);
        String token = service.issue(new AuthenticatedUser(-1L, "alice"));
        assertFalse(service.verify(token).isPresent());
    }
}
