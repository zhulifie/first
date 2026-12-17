package com.example.excelexport.domain.auth;

import java.time.LocalDateTime;

/**
 * 系统用户。passwordHash 只保存哈希，绝不保存明文密码。
 */
public class AppUser {

    private final Long id;
    private final String username;
    private final String passwordHash;
    private final LocalDateTime createdTime;
    private final LocalDateTime updatedTime;

    public AppUser(Long id, String username, String passwordHash,
                   LocalDateTime createdTime, LocalDateTime updatedTime) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.createdTime = createdTime;
        this.updatedTime = updatedTime;
    }

    /**
     * 新注册用户：id 由持久层生成，此处为 null；创建/更新时间为当前时间。
     */
    public static AppUser register(String username, String passwordHash) {
        LocalDateTime now = LocalDateTime.now();
        return new AppUser(null, username, passwordHash, now, now);
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public LocalDateTime getCreatedTime() {
        return createdTime;
    }

    public LocalDateTime getUpdatedTime() {
        return updatedTime;
    }
}
