package com.fitcore.dto.business;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.util.Set;

/** Closed contracts: actor/owner, generated IDs and internal fields are never bindable. */
public class BusinessRequest {
    private static final Set<String> PROTECTED = Set.of("id", "clientId", "utilizatorId", "trainerId",
            "client", "trainer", "antrenor", "user", "rol", "role", "email", "parola", "password",
            "passwordEncoding", "passwordResetRequired", "status", "createdAt", "dataCreare",
            "dataActivare", "dataExpirare", "esteActiv", "locuriDisponibile", "plan", "planId",
            "pret", "pretBani", "moneda", "currency", "entitlements", "paid", "paymentStatus", "stare", "sursa",
            "inceputLa", "expiraLa", "incheiatLa", "creatLa", "predecessorId", "termeni", "pretBaniSnapshot");

    public static void rejectField(String field) {
        if (PROTECTED.contains(field)) throw new ProtectedFieldException();
        throw new InvalidRequestException();
    }
    @JsonAnySetter public final void unknown(String field, Object ignored) { rejectField(field); }
    public static final class ProtectedFieldException extends RuntimeException {}
    public static final class InvalidRequestException extends RuntimeException {}
}
