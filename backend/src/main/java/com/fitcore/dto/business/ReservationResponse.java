package com.fitcore.dto.business;

import com.fitcore.model.Rezervare;

public record ReservationResponse(Long id, ClassResponse clasa, String status) {
    public static ReservationResponse from(Rezervare reservation) {
        return new ReservationResponse(reservation.getId(), ClassResponse.from(reservation.getClasa()), reservation.getStatus());
    }
}
