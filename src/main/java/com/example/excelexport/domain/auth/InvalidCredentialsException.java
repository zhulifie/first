package com.example.excelexport.domain.auth;

/**
 * 登录失败。消息刻意不区分“用户不存在”与“密码错误”，避免泄露用户名是否存在。
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("用户名或密码错误");
    }
}
