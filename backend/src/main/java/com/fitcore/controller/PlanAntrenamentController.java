package com.fitcore.controller;

import com.fitcore.dto.PlanAntrenamentRequest;
import com.fitcore.model.Exercitiu;
import com.fitcore.model.PlanAntrenament;
import com.fitcore.service.PlanAntrenamentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import com.fitcore.security.ResourceAccess;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/plans")
public class PlanAntrenamentController {
    @Autowired private ResourceAccess access;

    @Autowired
    private PlanAntrenamentService planAntrenamentService;

    @PostMapping
    public ResponseEntity<?> createPlan(@RequestBody PlanAntrenamentRequest request) {
        request.setTrainerId(access.actor(request.getTrainerId()));
        try {
            PlanAntrenament plan = planAntrenamentService.createPlan(request);
            return ResponseEntity.ok(Map.of("id", plan.getId(), "message", "Planul a fost creat cu succes."));
        } catch (RuntimeException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/trainer/{trainerId}")
    @PreAuthorize("@access.own(#trainerId)")
    public ResponseEntity<List<Map<String, Object>>> getPlansForTrainer(@PathVariable Long trainerId) {
        List<Map<String, Object>> result = planAntrenamentService.getPlansForTrainer(trainerId).stream().map(plan -> {
            Map<String, Object> dto = new HashMap<>();
            dto.put("id", plan.getId());
            dto.put("clientId", plan.getClient().getId());
            dto.put("clientName", plan.getClient().getNume());
            dto.put("status", plan.getStatus());
            dto.put("tipPlan", plan.getTipPlan());
            dto.put("exercitiiCount", plan.getExercitii() == null ? 0 : plan.getExercitii().size());
            dto.put("dataCreare", plan.getDataCreare());
            return dto;
        }).collect(Collectors.toList());
        return ResponseEntity.ok(result);
    }

    @GetMapping("/client/{clientId}/active")
    @PreAuthorize("@access.own(#clientId)")
    public ResponseEntity<?> getActivePlanForClient(@PathVariable Long clientId) {
        PlanAntrenament plan = planAntrenamentService.getActivePlanForClient(clientId);
        if (plan == null) {
            return ResponseEntity.ok(Map.of("message", "Nu există plan activ."));
        }

        Map<String, Object> response = new HashMap<>();
        response.put("id", plan.getId());
        response.put("status", plan.getStatus());
        response.put("tipPlan", plan.getTipPlan());
        response.put("dataCreare", plan.getDataCreare());
        response.put("clientName", plan.getClient().getNume());
        response.put("trainerName", plan.getAntrenor().getNume());
        response.put("exercitii", plan.getExercitii().stream().map(ex -> {
            Map<String, Object> exerciseDto = new HashMap<>();
            exerciseDto.put("id", ex.getId());
            exerciseDto.put("nume", ex.getNume());
            exerciseDto.put("serii", ex.getSerii());
            exerciseDto.put("repetari", ex.getRepetari());
            return exerciseDto;
        }).collect(Collectors.toList()));
        return ResponseEntity.ok(response);
    }
}
