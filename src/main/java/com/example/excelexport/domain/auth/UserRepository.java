package com.example.excelexport.domain.auth;

import java.util.Optional;

public interface UserRepository {

    Optional<AppUser> findByUsername(String username);

    /**
     * 保存新用户，返回带 id 的用户。
     * 用户名已存在时抛 {@link DuplicateUsernameException}。
     */
    AppUser save(AppUser user);
}
