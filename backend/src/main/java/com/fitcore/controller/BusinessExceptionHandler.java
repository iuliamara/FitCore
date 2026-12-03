package com.fitcore.controller;

import com.fitcore.dto.business.BusinessRequest.*;
import com.fitcore.service.BusinessRuleException;
import com.fitcore.service.TargetNotFoundException;
import com.fitcore.membership.MembershipException;
import jakarta.validation.ConstraintViolationException;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataAccessException;
import java.sql.SQLException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.HttpMediaTypeNotSupportedException;

/** Business endpoints only; Task 03 authentication and filter/CSRF errors stay unchanged. */
@RestControllerAdvice(assignableTypes = {AbonamentController.class, ClasaGroupController.class,
        RezervareController.class, ColaborareController.class, PlanAntrenamentController.class, com.fitcore.billing.BillingController.class})
public class BusinessExceptionHandler {
    @ExceptionHandler(com.fitcore.billing.BillingFailure.class)
    ResponseEntity<?> billing(com.fitcore.billing.BillingFailure failure) { return error(failure.status,failure.getMessage()); }
    @ExceptionHandler(MembershipException.class)
    ResponseEntity<?> membership(MembershipException failure) {
        return ResponseEntity.status(failure.status()).body(failure.required()==null
                ? Map.of("error", failure.getMessage())
                : Map.of("error", failure.getMessage(), "requiredEntitlement", failure.required().name()));
    }
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<?> denied() { return error(403, "ACCESS_DENIED"); }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<?> unreadable(HttpMessageNotReadableException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ProtectedFieldException) return denied();
        }
        return invalid();
    }
    @ExceptionHandler({ConstraintViolationException.class, MethodArgumentTypeMismatchException.class,
            InvalidRequestException.class, IllegalArgumentException.class})
    ResponseEntity<?> invalid() { return error(400, "INVALID_REQUEST"); }
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<?> media() { return error(415, "INVALID_CONTENT_TYPE"); }
    @ExceptionHandler(ProtectedFieldException.class)
    ResponseEntity<?> protectedField() { return denied(); }
    @ExceptionHandler(TargetNotFoundException.class)
    ResponseEntity<?> notFound() { return error(404, "NOT_FOUND"); }
    @ExceptionHandler(BusinessRuleException.class)
    ResponseEntity<?> business(BusinessRuleException failure) { return error(400, failure.getMessage()); }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<?> conflict(jakarta.servlet.http.HttpServletRequest request) {
        return request.getRequestURI().equals("/api/billing/webhooks/stripe")
                ? error(503,"WEBHOOK_RETRY") : error(409,"RESOURCE_CONFLICT");
    }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<?> database(DataAccessException failure, jakarta.servlet.http.HttpServletRequest request) {
        if (request.getRequestURI().equals("/api/billing/webhooks/stripe")) return error(503,"WEBHOOK_RETRY");
        // Hibernate's SQLite dialect can wrap FK constraints as JpaSystemException.
        // Classify the vendor's primary constraint code, never its message or SQL.
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && (sql.getErrorCode() & 255) == 19) return conflict(request);
            if (cause instanceof SQLException sql && java.util.Set.of(5,6).contains(sql.getErrorCode() & 255)
                    && (request.getRequestURI().startsWith("/api/abonamente") || request.getRequestURI().startsWith("/api/billing")))
                return error(409,request.getRequestURI().startsWith("/api/abonamente")?"MEMBERSHIP_CONFLICT":"RESOURCE_CONFLICT");
        }
        return error(500, "INTERNAL_ERROR");
    }
    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<?> unexpected(RuntimeException failure, jakarta.servlet.http.HttpServletRequest request) {
        // Transaction/EntityManager failures may not be translated to DataAccessException.
        // Only membership write contention is a predictable domain conflict here.
        if (request.getRequestURI().startsWith("/api/abonamente") || request.getRequestURI().startsWith("/api/billing")) {
            for (Throwable cause=failure; cause!=null; cause=cause.getCause()) {
                if (cause instanceof SQLException sql && java.util.Set.of(5,6).contains(sql.getErrorCode() & 255))
                    return error(409,request.getRequestURI().startsWith("/api/abonamente")?"MEMBERSHIP_CONFLICT":"RESOURCE_CONFLICT");
            }
        }
        return error(500, "INTERNAL_ERROR");
    }
    private ResponseEntity<?> error(int status, String code) {
        return ResponseEntity.status(status).body(Map.of("error", code));
    }
}
