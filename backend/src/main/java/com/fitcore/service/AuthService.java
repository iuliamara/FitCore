package com.fitcore.service;

import com.fitcore.dto.account.*;
import com.fitcore.model.Client;
import com.fitcore.security.ResourceAccess;
import org.springframework.beans.factory.annotation.Autowired;
import com.fitcore.repository.ClientRepository;
import com.fitcore.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    @Autowired private ResourceAccess access;
    @Autowired private org.springframework.context.ApplicationEventPublisher events;
    private final UserRepository users;
    private final ClientRepository clients;
    private final PasswordEncoder encoder;
    public AuthService(UserRepository users, ClientRepository clients, PasswordEncoder encoder) {
        this.users = users; this.clients = clients; this.encoder = encoder;
    }
    @Transactional
    public AccountResponse register(RegistrationRequest request) {
        if (users.findByEmailIgnoreCase(request.getEmail()).isPresent()) throw new DuplicateEmailException();
        Client client = new Client();
        client.setNume(request.getNume().strip()); client.setEmail(request.getEmail());
        client.setRol("CLIENT"); client.setParola(encoder.encode(request.getPassword()));
        // Preserve the existing signup -> fitness profile onboarding.
        client.setGreutate(0d); client.setInaltime(0d); client.setObiectiv("tonifiere");
        var response = AccountResponse.from(clients.saveAndFlush(client));
        events.publishEvent(new com.fitcore.membership.MembershipCatalogueEvents.AdminChanged());
        return response;
    }
    @Transactional(readOnly = true)
    public AccountResponse current(Long id) {
        if (!access.own(id)) throw ResourceAccess.denied();
        return AccountResponse.from(users.findById(id).orElseThrow());
    }
    @Transactional
    public AccountResponse updateProfile(Long id, ProfileRequest request) {
        access.requireOwn("CLIENT", id);
        Client client = clients.findById(id).orElseThrow();
        client.setNume(request.getNume().strip()); client.setGreutate(request.getGreutate());
        client.setInaltime(request.getInaltime()); client.setObiectiv(request.getObiectiv().strip());
        var response = AccountResponse.from(clients.saveAndFlush(client));
        events.publishEvent(new com.fitcore.membership.MembershipCatalogueEvents.AdminChanged());
        return response;
    }
    public static final class DuplicateEmailException extends RuntimeException {}
}
