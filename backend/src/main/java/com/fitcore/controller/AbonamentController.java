package com.fitcore.controller;

import com.fitcore.dto.business.*;
import com.fitcore.service.AbonamentService;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/abonamente")
public class AbonamentController {
    private final AbonamentService service;
    public AbonamentController(AbonamentService service) { this.service = service; }
    @GetMapping("/tipuri")
    public List<OfferResponse> getTipuri() { return service.getAllTipuri(); }
    @GetMapping("/client/{clientId}/activ")
    public ResponseEntity<MembershipResponse> getAbonamentActiv(@PathVariable Long clientId) {
        var membership = service.getAbonamentActiv(clientId);
        return membership == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(membership);
    }
    @PostMapping("/activeaza")
    public MembershipResponse activate(@RequestBody MembershipActivationRequest request) {
        return service.activeazaAbonament(request);
    }
    @PostMapping
    public OfferResponse add(@RequestBody OfferRequest request) { return service.addTipAbonament(request); }
    @PutMapping("/{id}")
    public OfferResponse update(@PathVariable Long id, @RequestBody OfferRequest request) {
        return service.updateTipAbonament(id, request);
    }
    @PutMapping("/{id}/activeaza")
    public OfferResponse reactivate(@PathVariable Long id, @RequestBody(required = false) BusinessRequest ignored) {
        return service.activeazaTip(id);
    }
    @PutMapping("/{id}/arhiveaza")
    public OfferResponse archive(@PathVariable Long id, @RequestBody(required = false) BusinessRequest ignored) {
        return service.arhiveazaTip(id);
    }
}
