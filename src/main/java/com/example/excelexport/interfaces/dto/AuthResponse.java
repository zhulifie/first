package com.example.excelexport.interfaces.dto;

/**
 * 注册/登录成功响应。tokenType 固定为 Bearer，客户端以
 * Authorization: Bearer &lt;token&gt; 方式携带。
 */
public class AuthResponse {

    private final String token;
    private final String tokenType;
    private final long expiresInSeconds;
    private final Long userId;
    private final String username;

    public AuthResponse(String token, long expiresInSeconds, Long userId, String username) {
        this.token = token;
        this.tokenType = "Bearer";
        this.expiresInSeconds = expiresInSeconds;
        this.userId = userId;
        this.username = username;
    }

    public String getToken() {
        return token;
    }

    public String getTokenType() {
        return tokenType;
    }

    public long getExpiresInSeconds() {
        return expiresInSeconds;
    }

    public Long getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }
}
