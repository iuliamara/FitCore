package com.fitcore.dto.business;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fitcore.model.TipAbonament;
import com.fitcore.model.Entitlement;
import java.util.Set;

public record OfferResponse(Long id, String denumire, Long pretBani, String moneda, Integer durataZile,
        String beneficii, Set<Entitlement> entitlements, Boolean esteActiv, boolean disponibil, boolean necesitaRevizuire,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean checkoutAvailable) {
    public static OfferResponse from(TipAbonament offer) {
        return from(offer, false);
    }
    public static OfferResponse from(TipAbonament offer, boolean checkoutAvailable) {
        return new OfferResponse(offer.getId(),offer.getDenumire(),offer.getPretBani(),offer.getMoneda(),offer.getDurataZile(),
                offer.getBeneficii(),Set.copyOf(offer.getEntitlements()),offer.getEsteActiv(),offer.disponibil(),!Boolean.TRUE.equals(offer.getTermeniConfirmati()),
                checkoutAvailable ? Boolean.TRUE : null);
    }
}
