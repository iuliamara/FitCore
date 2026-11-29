package com.fitcore.dto.business;

import com.fitcore.model.AbonamentClient;
import java.time.LocalDate;

public record MembershipResponse(Long id, OfferResponse tip, LocalDate dataActivare,
        LocalDate dataExpirare, Boolean esteActiv) {
    public static MembershipResponse from(AbonamentClient membership) {
        return new MembershipResponse(membership.getId(), OfferResponse.from(membership.getTip()),
                membership.getDataActivare(), membership.getDataExpirare(), membership.getEsteActiv());
    }
}
