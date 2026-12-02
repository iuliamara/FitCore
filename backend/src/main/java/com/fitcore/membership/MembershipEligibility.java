package com.fitcore.membership;

import com.fitcore.model.AbonamentClient;
import com.fitcore.model.AbonamentClient.Stare;
import com.fitcore.model.Entitlement;
import com.fitcore.repository.AbonamentClientRepository;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class MembershipEligibility {
    private final AbonamentClientRepository memberships;
    private final Clock clock;
    public MembershipEligibility(AbonamentClientRepository memberships, Clock clock) { this.memberships=memberships; this.clock=clock; }
    public static boolean valid(AbonamentClient membership, long now) {
        return membership.getStare()==Stare.OPEN && membership.getInceputLa()<=now && now<membership.getExpiraLa();
    }
    public static String validity(AbonamentClient membership, long now) {
        if (membership.getStare()!=Stare.OPEN) return membership.getStare().name();
        if (now<membership.getInceputLa()) return "FUTURE";
        return now>=membership.getExpiraLa() ? "EXPIRED" : "ACTIVE";
    }
    public List<AbonamentClient> history(Long client) { return memberships.findByClientIdOrderByInceputLaDescIdDesc(client); }
    public AbonamentClient current(Long client) {
        long now=clock.millis();
        return history(client).stream().filter(m->valid(m,now)).findFirst().orElse(null);
    }
    public record Decision(boolean eligible, String reason, AbonamentClient membership) {}
    public Decision evaluate(Long client, Entitlement required) {
        var all=history(client);
        long now=clock.millis();
        var current=all.stream().filter(m->valid(m,now)).findFirst().orElse(null);
        if (current!=null) return required==null || current.getEntitlements().contains(required)
                ? new Decision(true,null,current) : new Decision(false,"ENTITLEMENT_REQUIRED",current);
        String reason=all.isEmpty() ? "MEMBERSHIP_REQUIRED"
                : all.stream().anyMatch(m->m.getStare()==Stare.OPEN && m.getInceputLa()>now) ? "MEMBERSHIP_NOT_STARTED"
                : all.stream().anyMatch(m->m.getStare()==Stare.OPEN && m.getExpiraLa()<=now) ? "MEMBERSHIP_EXPIRED"
                : "MEMBERSHIP_ENDED";
        return new Decision(false,reason,null);
    }
    public AbonamentClient require(Long client, Entitlement entitlement) {
        var decision=evaluate(client,entitlement);
        if (!decision.eligible()) throw new MembershipException(422,decision.reason(),entitlement);
        return decision.membership();
    }
}
