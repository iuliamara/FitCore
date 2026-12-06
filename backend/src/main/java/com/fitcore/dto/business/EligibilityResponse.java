package com.fitcore.dto.business;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fitcore.model.Entitlement;
import java.time.Instant;
import java.util.Set;

public record EligibilityResponse(boolean valid, Long membershipId, Set<Entitlement> entitlements,
        String reason, Instant evaluatedAt, boolean localSimulationEnabled,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean stripeEnabled) {}
