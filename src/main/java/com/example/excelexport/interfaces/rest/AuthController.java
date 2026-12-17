package com.example.excelexport.interfaces.rest;

import com.example.excelexport.application.service.AuthApplicationService;
import com.example.excelexport.interfaces.dto.AuthResponse;
import com.example.excelexport.interfaces.dto.LoginRequest;
import com.example.excelexport.interfaces.dto.RegisterRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import javax.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthApplicationService authApplicationService;
    private final boolean registrationEnabled;

    public AuthController(AuthApplicationService authApplicationService,
                          @Value("${auth.registration-enabled:true}") boolean registrationEnabled) {
        this.authApplicationService = authApplicationService;
        this.registrationEnabled = registrationEnabled;
    }

    /**
     * 注册成功后直接签发 token，免去客户端再调一次登录。
     */
    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        if (!registrationEnabled) {
            // 生产环境可关闭自助注册（AUTH_REGISTRATION_ENABLED=false），账号改由管理员开通。
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "注册已关闭");
        }
        AuthApplicationService.LoginResult result =
                authApplicationService.registerAndLogin(request.getUsername(), request.getPassword());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(result));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthApplicationService.LoginResult result =
                authApplicationService.login(request.getUsername(), request.getPassword());
        return ResponseEntity.ok(toResponse(result));
    }

    private AuthResponse toResponse(AuthApplicationService.LoginResult result) {
        return new AuthResponse(result.getToken(), result.getExpiresInSeconds(),
                result.getUser().getId(), result.getUser().getUsername());
    }
}
