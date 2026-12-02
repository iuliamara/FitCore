package com.fitcore.dto.business;
import com.fitcore.membership.MembershipEligibility;
import com.fitcore.model.AbonamentClient;
import com.fitcore.model.Entitlement;
import java.time.Instant;
import java.util.Set;

public record MembershipResponse(Long id, Terms tip, Instant dataActivare, Instant dataExpirare, boolean esteActiv,
        String validitate, String stare, String sursa, String termeni, Instant creatLa, Instant incheiatLa, Long predecessorId) {
    public record Terms(Long id, String denumire, Long pretBani, String moneda, Integer durataZile,
            String beneficii, Set<Entitlement> entitlements) {}
    public static MembershipResponse from(AbonamentClient membership, long now) {
        var terms=new Terms(membership.getTip().getId(),membership.getDenumireSnapshot(),membership.getPretBaniSnapshot(),
                membership.getMonedaSnapshot(),membership.getDurataZileSnapshot(),membership.getBeneficiiSnapshot(),Set.copyOf(membership.getEntitlements()));
        return new MembershipResponse(membership.getId(),terms,Instant.ofEpochMilli(membership.getInceputLa()),
                Instant.ofEpochMilli(membership.getExpiraLa()),MembershipEligibility.valid(membership,now),
                MembershipEligibility.validity(membership,now),membership.getStare().name(),membership.getSursa().name(),
                membership.getTermeni().name(),instant(membership.getCreatLa()),instant(membership.getIncheiatLa()),membership.getPredecessorId());
    }
    private static Instant instant(Long epoch) { return epoch==null ? null : Instant.ofEpochMilli(epoch); }
}
