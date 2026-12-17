package com.example.excelexport.interfaces.dto;

import lombok.Getter;
import lombok.Setter;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;

@Getter
@Setter
public class RegisterRequest {

    @NotBlank(message = "用户名不能为空")
    @Size(min = 3, max = 32, message = "用户名长度需为 3-32 个字符")
    @Pattern(regexp = "^[A-Za-z0-9_.-]+$",
            message = "用户名只能包含字母、数字、下划线、点和连字符")
    private String username;

    // 字符数上限 72；UTF-8 字节数上限也在服务层校验（BCrypt 只处理前 72 字节）。
    @NotBlank(message = "密码不能为空")
    @Size(min = 8, max = 72, message = "密码长度需为 8-72 个字符")
    private String password;
}
