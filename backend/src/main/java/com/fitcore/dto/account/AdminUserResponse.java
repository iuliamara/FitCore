package com.fitcore.dto.account;

public record AdminUserResponse(Long id, String nume, String email, String rol,
        String membershipStatus, String membershipType, Long activeClients, Long pendingRequests) {}
