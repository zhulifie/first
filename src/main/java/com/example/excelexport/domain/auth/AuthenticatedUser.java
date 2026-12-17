package com.example.excelexport.domain.auth;

/**
 * 已通过鉴权的用户身份，只携带 id 与用户名，不含密码等敏感信息。
 * 作为 SecurityContext 中的 principal 使用。
 */
public class AuthenticatedUser {

    private final Long id;
    private final String username;

    public AuthenticatedUser(Long id, String username) {
        this.id = id;
        this.username = username;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }
}
