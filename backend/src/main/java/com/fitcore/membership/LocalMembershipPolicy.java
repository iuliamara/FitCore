package com.fitcore.membership;

import com.fitcore.config.DatabaseLocation;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LocalMembershipPolicy {
    private final boolean enabled;
    public LocalMembershipPolicy(DatabaseLocation location,
            @Value("${fitcore.membership.local-activation-enabled:false}") boolean requested,
            @Value("${fitcore.stripe.enabled:false}") boolean stripeEnabled) {
        enabled = requested && !stripeEnabled && Set.of("dev", "demo", "test").contains(location.environment());
    }
    public boolean enabled() { return enabled; }
    public void requireEnabled() {
        if (!enabled) throw new MembershipException(409, "LOCAL_SIMULATION_DISABLED");
    }
}
