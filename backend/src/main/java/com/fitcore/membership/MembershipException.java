package com.fitcore.membership;
import com.fitcore.model.Entitlement;

public class MembershipException extends RuntimeException {
    private final int status;
    private final Entitlement required;
    public MembershipException(int status, String code) { this(status, code, null); }
    public MembershipException(int status, String code, Entitlement required) { super(code); this.status=status; this.required=required; }
    public int status() { return status; }
    public Entitlement required() { return required; }
}
