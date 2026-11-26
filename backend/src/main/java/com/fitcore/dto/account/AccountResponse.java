package com.fitcore.dto.account;

import com.fitcore.model.Client;
import com.fitcore.model.User;

public record AccountResponse(Long id, String nume, String email, String rol,
        Double greutate, Double inaltime, String obiectiv) {
    public static AccountResponse from(User user) {
        Client client = user instanceof Client c ? c : null;
        return new AccountResponse(user.getId(), user.getNume(), user.getEmail(), user.getRol(),
                client == null ? null : client.getGreutate(), client == null ? null : client.getInaltime(),
                client == null ? null : client.getObiectiv());
    }
}
