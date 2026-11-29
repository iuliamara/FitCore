package com.fitcore.dto.business;

import com.fitcore.model.TipAbonament;

public record OfferResponse(Long id, String denumire, Double pret, Integer durataZile,
        String beneficii, Boolean esteActiv) {
    public static OfferResponse from(TipAbonament offer) {
        return new OfferResponse(offer.getId(), offer.getDenumire(), offer.getPret(), offer.getDurataZile(),
                offer.getBeneficii(), offer.getEsteActiv());
    }
}
