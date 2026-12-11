package com.fitcore.service;

/** Public business error codes without database exception text. */
public final class BusinessRuleException extends RuntimeException {
    private final int status;
    public BusinessRuleException(String code) { this(code, 400); }
    public BusinessRuleException(String code, int status) {
        super(code);
        this.status = status;
    }
    public int status() { return status; }
}
