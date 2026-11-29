package com.fitcore.controller;

import com.fitcore.dto.business.*;
import com.fitcore.service.ClasaGroupService;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/clase")
public class ClasaGroupController {
    private final ClasaGroupService service;
    public ClasaGroupController(ClasaGroupService service) { this.service = service; }
    @GetMapping
    public List<ClassResponse> list(@RequestParam(required = false) Long trainerId) {
        return trainerId == null ? service.getAllClases() : service.getClasesByTrainer(trainerId);
    }
    @PostMapping
    public ClassResponse create(@RequestBody ClassRequest request) { return service.createClasa(request); }
    @PutMapping("/{id}")
    public ClassResponse update(@PathVariable Long id, @RequestBody ClassRequest request) { return service.updateClasa(id, request); }
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, @RequestBody(required = false) BusinessRequest ignored) {
        service.deleteClasa(id);
        return ResponseEntity.ok().build();
    }
}
