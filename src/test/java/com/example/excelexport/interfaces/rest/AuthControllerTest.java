package com.example.excelexport.interfaces.rest;

import com.example.excelexport.interfaces.dto.RegisterRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class AuthControllerTest {

    @Test
    public void registerReturns403WhenRegistrationDisabled() {
        AuthController controller = new AuthController(null, false);
        RegisterRequest request = new RegisterRequest();
        request.setUsername("alice01");
        request.setPassword("password123");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.register(request));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }
}
