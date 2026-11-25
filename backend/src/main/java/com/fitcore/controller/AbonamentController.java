package com.fitcore.controller;

import com.fitcore.model.TipAbonament;
import com.fitcore.service.AbonamentService;
import com.fitcore.model.AbonamentClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/abonamente")
@CrossOrigin(origins = "http://localhost:5173")
public class AbonamentController {

    @Autowired
    private AbonamentService abonamentService;

    @GetMapping("/tipuri")
    public List<TipAbonament> getTipuri() {
        return abonamentService.getAllTipuri();
    }

    @GetMapping("/client/{clientId}/activ")
    public ResponseEntity<AbonamentClient> getAbonamentActiv(@PathVariable("clientId") Long clientId) {
        AbonamentClient abonament = abonamentService.getAbonamentActiv(clientId);
        if (abonament != null) {
            return ResponseEntity.ok(abonament);
        } else {
            return ResponseEntity.noContent().build();
        }
    }

    @PostMapping("/activeaza")
    public ResponseEntity<?> activeaza(
            @RequestBody(required = false) Map<String, Long> payload,
            @RequestParam(name = "clientId", required = false) Long clientId,
            @RequestParam(name = "tipId", required = false) Long tipId) {
        try {
            if (payload != null) {
                if (clientId == null) clientId = payload.get("clientId");
                if (tipId == null) tipId = payload.get("tipId");
                if (tipId == null) tipId = payload.get("tipAbonamentId");
            }
            if (clientId == null || tipId == null) {
                return ResponseEntity.badRequest().body("clientId și tipId sunt obligatorii.");
            }
            return ResponseEntity.ok(abonamentService.activeazaAbonament(clientId, tipId));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<TipAbonament> update(
            @PathVariable("id") Long id, 
            @RequestBody TipAbonament details) {
        try {
            TipAbonament updated = abonamentService.updateTipAbonament(id, details);
            return ResponseEntity.ok(updated);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping
    public ResponseEntity<?> add(@RequestBody TipAbonament tip) {
        try {
            TipAbonament nou = abonamentService.addTipAbonament(tip);
            return ResponseEntity.ok(nou);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PutMapping("/{id}/activeaza")
    public ResponseEntity<?> activeaza(@PathVariable("id") Long id) {
        try {
            TipAbonament updated = abonamentService.activeazaTip(id);
            return ResponseEntity.ok(updated);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PutMapping("/{id}/arhiveaza")
    public ResponseEntity<?> arhiveaza(@PathVariable("id") Long id) {
        try {
            TipAbonament updated = abonamentService.arhiveazaTip(id);
            return ResponseEntity.ok(updated);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}