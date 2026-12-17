package com.example.excelexport.application.service;

import com.example.excelexport.domain.auth.AppUser;
import com.example.excelexport.domain.auth.AuthenticatedUser;
import com.example.excelexport.domain.auth.InvalidCredentialsException;
import com.example.excelexport.domain.auth.PasswordHasher;
import com.example.excelexport.domain.auth.TokenIssuer;
import com.example.excelexport.domain.auth.UserRepository;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthApplicationService {

    private final UserRepository userRepository;
    private final PasswordHasher passwordHasher;
    private final TokenIssuer tokenIssuer;

    /**
     * 用户不存在时用来跑一次密码校验的占位哈希，构造时预生成。
     * 这样“用户不存在”和“密码错误”两条路径的耗时接近，
     * 避免通过响应时间枚举已注册用户名。
     */
    private final String dummyHash;

    public AuthApplicationService(UserRepository userRepository,
                                  PasswordHasher passwordHasher,
                                  TokenIssuer tokenIssuer) {
        this.userRepository = userRepository;
        this.passwordHasher = passwordHasher;
        this.tokenIssuer = tokenIssuer;
        this.dummyHash = passwordHasher.hash(UUID.randomUUID().toString());
    }

    /**
     * 注册新用户，返回已保存的用户身份（不签发令牌）。
     * 用户名重复时由仓储抛 DuplicateUsernameException。
     */
    public AuthenticatedUser register(String username, String password) {
        String normalizedUsername = normalizeUsername(username);
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("密码不能为空");
        }
        // BCrypt 只处理前 72 字节：按 UTF-8 字节数限制，避免超长密码被截断成等价密码。
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("密码过长（UTF-8 字节数不能超过 72）");
        }
        AppUser saved = userRepository.save(
                AppUser.register(normalizedUsername, passwordHasher.hash(password)));
        return new AuthenticatedUser(saved.getId(), saved.getUsername());
    }

    /**
     * 注册并直接签发令牌，供注册接口使用，免去注册后再走一次登录校验。
     */
    public LoginResult registerAndLogin(String username, String password) {
        AuthenticatedUser user = register(username, password);
        return new LoginResult(tokenIssuer.issue(user), tokenIssuer.expirationSeconds(), user);
    }

    /**
     * 登录校验。用户不存在与密码错误都抛 InvalidCredentialsException，
     * 且两条路径都执行一次密码哈希校验，不泄露用户名是否存在。
     */
    public LoginResult login(String username, String password) {
        String normalizedUsername = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        String rawPassword = password == null ? "" : password;
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            // 注册时已拒绝超长密码；登录时同样拒绝，避免截断等价密码绕过。
            passwordHasher.matches(rawPassword, dummyHash);
            throw new InvalidCredentialsException();
        }
        Optional<AppUser> found = userRepository.findByUsername(normalizedUsername);
        if (!found.isPresent()) {
            passwordHasher.matches(rawPassword, dummyHash);
            throw new InvalidCredentialsException();
        }
        AppUser user = found.get();
        if (!passwordHasher.matches(rawPassword, user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }
        AuthenticatedUser authenticated = new AuthenticatedUser(user.getId(), user.getUsername());
        return new LoginResult(tokenIssuer.issue(authenticated),
                tokenIssuer.expirationSeconds(), authenticated);
    }

    private String normalizeUsername(String username) {
        // 统一小写，避免 MySQL ci 排序规则与 H2 等环境大小写语义不一致
        String normalized = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("用户名不能为空");
        }
        return normalized;
    }

    public static final class LoginResult {

        private final String token;
        private final long expiresInSeconds;
        private final AuthenticatedUser user;

        public LoginResult(String token, long expiresInSeconds, AuthenticatedUser user) {
            this.token = token;
            this.expiresInSeconds = expiresInSeconds;
            this.user = user;
        }

        public String getToken() {
            return token;
        }

        public long getExpiresInSeconds() {
            return expiresInSeconds;
        }

        public AuthenticatedUser getUser() {
            return user;
        }
    }
}
