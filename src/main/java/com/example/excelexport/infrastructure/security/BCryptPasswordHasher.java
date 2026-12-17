package com.example.excelexport.infrastructure.security;

import com.example.excelexport.domain.auth.PasswordHasher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * BCrypt 密码哈希。BCrypt 自带随机盐，同一明文每次哈希结果不同，
 * 校验只能走 matches，不能比较哈希字符串。
 */
@Component
public class BCryptPasswordHasher implements PasswordHasher {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Override
    public String hash(String rawPassword) {
        return encoder.encode(rawPassword);
    }

    @Override
    public boolean matches(String rawPassword, String passwordHash) {
        if (rawPassword == null || passwordHash == null) {
            return false;
        }
        try {
            return encoder.matches(rawPassword, passwordHash);
        } catch (IllegalArgumentException e) {
            // 库里哈希格式损坏时按校验失败处理，不要让登录接口 500。
            return false;
        }
    }
}
