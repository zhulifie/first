package com.example.excelexport.domain.auth;

public class DuplicateUsernameException extends RuntimeException {

    public DuplicateUsernameException() {
        super("用户名已存在");
    }
}
