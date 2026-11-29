package com.fitcore.controller;

import com.fitcore.dto.business.*;
import com.fitcore.service.RezervareService;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/rezervari")
public class RezervareController {
    private final RezervareService service;
    public RezervareController(RezervareService service) { this.service = service; }
    @GetMapping("/user/{userId}")
    public List<ReservationResponse> list(@PathVariable Long userId) { return service.getRezervariByUser(userId); }
    @PostMapping
    public ReservationResponse create(@RequestBody ReservationRequest request) { return service.createRezervare(request); }
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> cancel(@PathVariable Long id, @RequestBody(required = false) BusinessRequest ignored) {
        service.cancelRezervare(id);
        return ResponseEntity.ok().build();
    }
}
