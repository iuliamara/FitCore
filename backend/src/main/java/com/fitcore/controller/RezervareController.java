package com.fitcore.controller;

import com.fitcore.model.Rezervare;
import com.fitcore.service.RezervareService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rezervari")
@CrossOrigin(origins = "http://localhost:5173")
public class RezervareController {

    @Autowired
    private RezervareService rezervareService;

    @GetMapping("/user/{userId}")
    public List<Rezervare> getRezervariByUser(@PathVariable("userId") Long userId) {
        return rezervareService.getRezervariByUser(userId);
    }

    @DeleteMapping("/{id}")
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
        try {
            Long utilizatorId = payload.get("utilizatorId");
            Long clasaId = payload.get("clasaId");
            Rezervare noua = rezervareService.createRezervare(utilizatorId, clasaId);
            return ResponseEntity.ok(noua);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}