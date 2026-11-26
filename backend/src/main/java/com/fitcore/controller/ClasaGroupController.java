package com.fitcore.controller;

import com.fitcore.model.ClasaGroup;
import com.fitcore.service.ClasaGroupService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import com.fitcore.security.ResourceAccess;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.access.AccessDeniedException;

@RestController
@RequestMapping("/api/clase")
public class ClasaGroupController {
    @Autowired private ResourceAccess access;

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
        if (clasa.getId() != null) throw new AccessDeniedException("Forbidden");
        clasa.setTrainerId(access.actor(clasa.getTrainerId()));
        ClasaGroup created = clasaGroupService.createClasa(clasa);
        return ResponseEntity.ok(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@access.trainingClass(#id)")
    public ResponseEntity<ClasaGroup> updateClasa(@PathVariable("id") Long id, @RequestBody ClasaGroup details) {
        if (details.getId() != null && !id.equals(details.getId())) throw new AccessDeniedException("Forbidden");
        details.setTrainerId(access.actor(details.getTrainerId()));
        ClasaGroup updated = clasaGroupService.updateClasa(id, details);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@access.trainingClass(#id)")
    public ResponseEntity<?> deleteClasa(@PathVariable("id") Long id) {
        clasaGroupService.deleteClasa(id);
        return ResponseEntity.ok().build();
    }
}
