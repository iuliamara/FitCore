package com.fitcore.dto.business;
import com.fitcore.model.TipAbonament;
import com.fitcore.model.Entitlement;
import java.util.Set;

public record OfferResponse(Long id, String denumire, Long pretBani, String moneda, Integer durataZile,
        String beneficii, Set<Entitlement> entitlements, Boolean esteActiv, boolean disponibil, boolean necesitaRevizuire) {
    public static OfferResponse from(TipAbonament offer) {
        return new OfferResponse(offer.getId(),offer.getDenumire(),offer.getPretBani(),offer.getMoneda(),offer.getDurataZile(),
                offer.getBeneficii(),Set.copyOf(offer.getEntitlements()),offer.getEsteActiv(),offer.disponibil(),!Boolean.TRUE.equals(offer.getTermeniConfirmati()));
    }
}
