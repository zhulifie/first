package com.example.excelexport.application.service;

import com.example.excelexport.domain.auth.AppUser;
import com.example.excelexport.domain.auth.AuthenticatedUser;
import com.example.excelexport.domain.auth.DuplicateUsernameException;
import com.example.excelexport.domain.auth.InvalidCredentialsException;
import com.example.excelexport.domain.auth.PasswordHasher;
import com.example.excelexport.domain.auth.TokenIssuer;
import com.example.excelexport.domain.auth.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class AuthApplicationServiceTest {

    private final FakeUserRepository userRepository = new FakeUserRepository();
    private final AuthApplicationService service = new AuthApplicationService(
            userRepository, new FakePasswordHasher(), new FakeTokenIssuer());

    @Test
    public void registerTrimsUsernameAndReturnsSavedUser() {
        AuthenticatedUser user = service.register("  alice  ", "password123");

        assertNotNull(user.getId());
        assertEquals("alice", user.getUsername());
        // 仓储里存的是哈希而非明文。
        AppUser stored = userRepository.findByUsername("alice").get();
        assertEquals("hashed:password123", stored.getPasswordHash());
    }

    @Test
    public void registerAndLoginReturnsToken() {
        AuthApplicationService.LoginResult result =
                service.registerAndLogin("alice", "password123");

        assertEquals("token-" + result.getUser().getId(), result.getToken());
        assertEquals(3600L, result.getExpiresInSeconds());
        assertEquals("alice", result.getUser().getUsername());
    }

    @Test
    public void duplicateUsernameThrows() {
        service.register("alice", "password123");

        assertThrows(DuplicateUsernameException.class,
                () -> service.register("alice", "another-password"));
    }

    @Test
    public void loginWithCorrectPasswordReturnsToken() {
        AuthenticatedUser registered = service.register("alice", "password123");

        AuthApplicationService.LoginResult result = service.login("alice", "password123");

        assertEquals("token-" + registered.getId(), result.getToken());
        assertEquals(registered.getId(), result.getUser().getId());
        assertEquals("alice", result.getUser().getUsername());
    }

    @Test
    public void loginWithWrongPasswordThrowsInvalidCredentials() {
        service.register("alice", "password123");

        InvalidCredentialsException e = assertThrows(InvalidCredentialsException.class,
                () -> service.login("alice", "wrong-password"));
        assertEquals("用户名或密码错误", e.getMessage());
    }

    @Test
    public void loginWithUnknownUserThrowsSameInvalidCredentials() {
        InvalidCredentialsException e = assertThrows(InvalidCredentialsException.class,
                () -> service.login("nobody", "password123"));
        assertEquals("用户名或密码错误", e.getMessage());
    }

    private static class FakeUserRepository implements UserRepository {

        private final Map<String, AppUser> usersByUsername = new HashMap<>();
        private final AtomicLong idSequence = new AtomicLong(0L);

        @Override
        public Optional<AppUser> findByUsername(String username) {
            return Optional.ofNullable(usersByUsername.get(username));
        }

        @Override
        public AppUser save(AppUser user) {
            if (usersByUsername.containsKey(user.getUsername())) {
                throw new DuplicateUsernameException();
            }
            AppUser saved = new AppUser(idSequence.incrementAndGet(), user.getUsername(),
                    user.getPasswordHash(), user.getCreatedTime(), user.getUpdatedTime());
            usersByUsername.put(saved.getUsername(), saved);
            return saved;
        }
    }

    private static class FakePasswordHasher implements PasswordHasher {

        @Override
        public String hash(String rawPassword) {
            return "hashed:" + rawPassword;
        }

        @Override
        public boolean matches(String rawPassword, String passwordHash) {
            return passwordHash != null && passwordHash.equals(hash(rawPassword));
        }
    }

    private static class FakeTokenIssuer implements TokenIssuer {

        @Override
        public String issue(AuthenticatedUser user) {
            return "token-" + user.getId();
        }

        @Override
        public long expirationSeconds() {
            return 3600L;
        }
    }

    @Test
    public void usernameIsCaseInsensitive() {
        service.register("Alice01", "password123");
        AuthApplicationService.LoginResult result = service.login("alice01", "password123");
        assertEquals("alice01", result.getUser().getUsername());
        assertThrows(DuplicateUsernameException.class,
                () -> service.register("ALICE01", "another-password"));
    }
}
