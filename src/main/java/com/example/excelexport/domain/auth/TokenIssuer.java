package com.example.excelexport.domain.auth;

/**
 * 登录令牌签发端口，具体实现（JWT HS256）由基础设施层提供。
 */
public interface TokenIssuer {

    String issue(AuthenticatedUser user);

    long expirationSeconds();
}
