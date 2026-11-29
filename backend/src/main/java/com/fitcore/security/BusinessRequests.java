package com.fitcore.security;

import com.fitcore.dto.business.BusinessRequest.InvalidRequestException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;

@Component
public class BusinessRequests {
    private final Validator validator;
    public BusinessRequests(Validator validator) { this.validator = validator; }
    // Called after service authorization, so invalid bodies cannot bypass an ownership denial.
    public <T> T validate(T request) {
        if (request == null) throw new InvalidRequestException();
        var violations = validator.validate(request);
        if (!violations.isEmpty()) throw new ConstraintViolationException(violations);
        return request;
    }
    public Long id(Long id) {
        if (id == null || id <= 0) throw new InvalidRequestException();
        return id;
    }
}
