package com.fitcore.service;

/** Codes for existing booking failures; never carries database exception text. */
public final class BusinessRuleException extends RuntimeException {
    public BusinessRuleException(String code) { super(code); }
}
