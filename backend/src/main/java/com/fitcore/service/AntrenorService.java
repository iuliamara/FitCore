package com.fitcore.service;

import com.fitcore.model.Antrenor;
import com.fitcore.security.ResourceAccess;
import com.fitcore.model.User;
import com.fitcore.repository.AntrenorRepository;
import com.fitcore.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class AntrenorService {
    @Autowired private ResourceAccess access;

    @Autowired
    private AntrenorRepository antrenorRepository;

    @Autowired
    private UserRepository userRepository;

    public List<Antrenor> getAllAntrenori() {
        access.currentId();
        // Load all users with ANTRENOR role from antrenori table only (JOINED inheritance)
        // This avoids creating duplicate entries
        return antrenorRepository.findAll();
    }

    Optional<Antrenor> getAntrenorById(Long id) {
        access.currentId();
        return antrenorRepository.findById(id);
    }

    public Antrenor getOrCreateAntrenorById(Long id) {
        access.requireOwn("ANTRENOR", id);
        // Try to get from antrenori table first (JOINED inheritance)
        Optional<Antrenor> existing = antrenorRepository.findById(id);
        if (existing.isPresent()) {
            return existing.get();
        }
        
        // If not in antrenori but exists in users as ANTRENOR, throw error
        // Do not create duplicate rows
        User user = userRepository.findById(id)
                .filter(u -> "ANTRENOR".equals(u.getRol()))
                .orElseThrow(() -> new RuntimeException("Antrenorul nu a fost găsit."));
        
        throw new RuntimeException("Antrenorul " + id + " nu are intrare în tabela antrenori. Sincronizare necesară.");
    }

    public void syncAntrenoriTable() {
        access.deny();
        // Find all users with role ANTRENOR that don't have entries in antrenori table
        List<User> antrenoriUsers = userRepository.findByRol("ANTRENOR");
        List<Long> antrenoriIds = antrenorRepository.findAll().stream()
                .map(Antrenor::getId)
                .collect(Collectors.toList());

        for (User user : antrenoriUsers) {
            if (!antrenoriIds.contains(user.getId())) {
                // Create entry in antrenori table by creating an Antrenor with same ID
                Antrenor antrenor = new Antrenor();
                antrenor.setId(user.getId());
                antrenor.setNume(user.getNume());
                antrenor.setEmail(user.getEmail());
                antrenor.setParola(user.getParola());
                antrenor.setRol(user.getRol());
                antrenor.setSpecializare("General"); // Default specialization
                antrenorRepository.save(antrenor);
            }
        }
    }
}

