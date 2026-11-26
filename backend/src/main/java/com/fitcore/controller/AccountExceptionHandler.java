package com.fitcore.controller;

import com.fitcore.service.AuthService.DuplicateEmailException;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Never echo submitted values, SQL exceptions, credentials or rejected JSON. */
@RestControllerAdvice(assignableTypes = AuthController.class)
public class AccountExceptionHandler {
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<?> invalidCredentials() { return error(401, "INVALID_CREDENTIALS"); }
    @ExceptionHandler({DuplicateEmailException.class, DataIntegrityViolationException.class})
    ResponseEntity<?> duplicate() { return error(409, "EMAIL_UNAVAILABLE"); }
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    ResponseEntity<?> invalid() { return error(400, "INVALID_ACCOUNT_DATA"); }
    private ResponseEntity<?> error(int status, String code) {
        return ResponseEntity.status(status).body(Map.of("error", code));
    }
}
