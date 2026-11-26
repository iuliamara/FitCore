package com.fitcore.controller;

import com.fitcore.model.Rezervare;
import com.fitcore.service.RezervareService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import com.fitcore.security.ResourceAccess;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/rezervari")
public class RezervareController {
    @Autowired private ResourceAccess access;

    @Autowired
    private RezervareService rezervareService;

    @GetMapping("/user/{userId}")
    @PreAuthorize("@access.own(#userId)")
    public List<Rezervare> getRezervariByUser(@PathVariable("userId") Long userId) {
        return rezervareService.getRezervariByUser(userId);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@access.reservation(#id)")
    public ResponseEntity<?> cancelRezervare(@PathVariable("id") Long id) {
        try {
            rezervareService.cancelRezervare(id);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PostMapping
    public ResponseEntity<?> createRezervare(@RequestBody Map<String, Long> payload) {
        Long utilizatorId = access.actor(payload.get("utilizatorId"));
        try {
            Long clasaId = payload.get("clasaId");
            Rezervare noua = rezervareService.createRezervare(utilizatorId, clasaId);
            return ResponseEntity.ok(noua);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}
