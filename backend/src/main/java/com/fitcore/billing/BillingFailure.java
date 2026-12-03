package com.fitcore.billing;
public class BillingFailure extends RuntimeException {
    public final int status;
    public BillingFailure(int status,String code) { super(code); this.status=status; }
}
