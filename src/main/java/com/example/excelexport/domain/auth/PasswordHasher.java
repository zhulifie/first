package com.example.excelexport.domain.auth;

/**
 * 密码哈希端口，具体算法（BCrypt）由基础设施层实现。
 */
public interface PasswordHasher {

    String hash(String rawPassword);

    boolean matches(String rawPassword, String passwordHash);
}
