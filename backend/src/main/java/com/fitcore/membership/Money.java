package com.fitcore.membership;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Exact bani on new contracts. Deterministic decimal HALF_UP only for legacy conversion. */
public final class Money {
    public static final long MAX_BANI = 999_999_999_999L;
    private Money() {}
    public static long legacyRonToBani(String decimal) {
        BigDecimal ron = new BigDecimal(decimal);
        if (ron.signum() < 0) throw new IllegalArgumentException("Invalid legacy price");
        long bani = ron.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
        if (bani > MAX_BANI) throw new IllegalArgumentException("Legacy price exceeds supported monetary range");
        return bani;
    }
}
