package com.fitcore.dto.account;

import com.fasterxml.jackson.annotation.JsonAnySetter;

public abstract class StrictRequest {
    @JsonAnySetter
    public final void rejectUnknown(String field, Object value) {
        throw new IllegalArgumentException("Unsupported account field");
    }
}
