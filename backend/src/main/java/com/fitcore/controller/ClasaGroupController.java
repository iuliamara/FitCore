package com.fitcore.controller;

import com.fitcore.model.ClasaGroup;
import com.fitcore.service.ClasaGroupService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/clase")
@CrossOrigin(origins = {"http://localhost:5173", "http://localhost:5174"})
public class ClasaGroupController {

    @Autowired
    private ClasaGroupService clasaGroupService;

    @GetMapping
    public List<ClasaGroup> getAllClases(@RequestParam(required = false) Long trainerId) {
        if (trainerId != null) {
            return clasaGroupService.getClasesByTrainer(trainerId);
        }
        return clasaGroupService.getAllClases();
    }

    @PostMapping
    public ResponseEntity<ClasaGroup> createClasa(@RequestBody ClasaGroup clasa) {
        ClasaGroup created = clasaGroupService.createClasa(clasa);
        return ResponseEntity.ok(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ClasaGroup> updateClasa(@PathVariable("id") Long id, @RequestBody ClasaGroup details) {
        ClasaGroup updated = clasaGroupService.updateClasa(id, details);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteClasa(@PathVariable("id") Long id) {
        clasaGroupService.deleteClasa(id);
        return ResponseEntity.ok().build();
    }
}
