package com.fitcore.controller;

import com.fitcore.service.ClasaGroupService;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Collections;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.fitcore.model.Antrenor;
import com.fitcore.model.Client;
import com.fitcore.model.Colaborare;
import com.fitcore.service.AntrenorService;
import com.fitcore.service.ColaborareService;
import com.fitcore.security.ResourceAccess;
import org.springframework.security.access.prepost.PreAuthorize;


@RestController
@RequestMapping("/api")
public class ColaborareController {
    @Autowired private ResourceAccess access;

    @Autowired
    private ColaborareService colaborareService;

    @Autowired
    private ClasaGroupService clasaGroupService;

    @Autowired
    private AntrenorService antrenorService;

    @PostMapping("/admin/sync-antrenori")
    @PreAuthorize("denyAll()")
    public ResponseEntity<?> syncAntrenoriTable() {
        try {
            antrenorService.syncAntrenoriTable();
            return ResponseEntity.ok(Collections.singletonMap("message", "Tabelul antrenori a fost sincronizat."));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Eroare la sincronizare: " + e.getMessage());
        }
    }

    @GetMapping("/utilizatori/antrenori")
    public ResponseEntity<List<Map<String, Object>>> getAntrenori() {
        List<Map<String, Object>> result = antrenorService.getAllAntrenori().stream().map(trainer -> {
            Map<String, Object> dto = new HashMap<>();
            dto.put("id", trainer.getId());
            dto.put("nume", trainer.getNume());
            dto.put("specializare", trainer.getSpecializare() != null ? trainer.getSpecializare() : "Antrenor");
            return dto;
        }).toList();
        return ResponseEntity.ok(result);
    }

    @PostMapping("/colaborari/solicita")
    public ResponseEntity<?> solicitaColaborare(@RequestBody Map<String, Long> payload) {
        Long clientId = access.actor(payload.get("clientId"));
        Long trainerId = payload.get("trainerId");
        if (clientId == null || trainerId == null) {
            return ResponseEntity.badRequest().body("clientId și trainerId sunt obligatorii.");
        }

        try {
            Colaborare colaborare = colaborareService.requestTrainer(clientId, trainerId);
            Map<String, Object> response = new HashMap<>();
            response.put("id", colaborare.getId());
            response.put("message", "Cererea a fost trimisă.");
            return ResponseEntity.ok(response);
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/colaborari/activ/{clientId}")
    @PreAuthorize("@access.own(#clientId)")
    public ResponseEntity<?> getActiv(@PathVariable Long clientId) {
        return colaborareService.getActiveColaborare(clientId)
                .map(colaborare -> {
                    Antrenor trainer = colaborare.getTrainer();
                    Map<String, Object> dto = new HashMap<>();
                    dto.put("trainerId", trainer.getId());
                    dto.put("numeAntrenor", trainer.getNume());
                    dto.put("specializare", trainer.getSpecializare());
                    return ResponseEntity.ok(dto);
                })
                .orElse(ResponseEntity.ok(null));
    }

    @GetMapping("/colaborari/client/{clientId}/pending-trainers")
    @PreAuthorize("@access.own(#clientId)")
    public ResponseEntity<List<Long>> getPendingTrainerIds(@PathVariable Long clientId) {
        List<Long> trainerIds = colaborareService.getPendingAndAcceptedTrainerIds(clientId);
        return ResponseEntity.ok(trainerIds);
    }

    @GetMapping("/colaborari/trainer/{trainerId}/pending")
    @PreAuthorize("@access.own(#trainerId)")
    public ResponseEntity<List<Map<String, Object>>> getPendingRequests(@PathVariable Long trainerId) {
        List<Map<String, Object>> requests = colaborareService.getPendingRequests(trainerId).stream().map(colaborare -> {
            Map<String, Object> dto = new HashMap<>();
            dto.put("id", colaborare.getId());
            dto.put("clientId", colaborare.getClient().getId());
            dto.put("clientName", colaborare.getClient().getNume());
            dto.put("clientGoal", colaborare.getClient().getObiectiv());
            return dto;
        }).toList();
        return ResponseEntity.ok(requests);
    }

    @GetMapping("/colaborari/trainer/{trainerId}/accepted")
    @PreAuthorize("@access.own(#trainerId)")
    public ResponseEntity<List<Map<String, Object>>> getActiveClients(@PathVariable Long trainerId) {
        List<Map<String, Object>> clients = colaborareService.getActiveClients(trainerId).stream().map(colaborare -> {
            Map<String, Object> dto = new HashMap<>();
            dto.put("id", colaborare.getId());
            dto.put("clientId", colaborare.getClient().getId());
            dto.put("clientName", colaborare.getClient().getNume());
            dto.put("clientGoal", colaborare.getClient().getObiectiv());
            return dto;
        }).toList();
        return ResponseEntity.ok(clients);
    }

    @PutMapping("/colaborari/{colaborareId}/accept")
    @PreAuthorize("@access.collaboration(#colaborareId)")
    public ResponseEntity<?> acceptRequest(@PathVariable Long colaborareId) {
        try {
            colaborareService.acceptRequest(colaborareId);
            return ResponseEntity.ok(Collections.singletonMap("message", "Cererea a fost acceptată."));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PutMapping("/colaborari/{colaborareId}/reject")
    @PreAuthorize("@access.collaboration(#colaborareId)")
    public ResponseEntity<?> rejectRequest(@PathVariable Long colaborareId) {
        try {
            colaborareService.rejectRequest(colaborareId);
            return ResponseEntity.ok(Collections.singletonMap("message", "Cererea a fost refuzată."));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/trainer/{trainerId}/dashboard-stats")
    @PreAuthorize("@access.own(#trainerId)")
    public ResponseEntity<Map<String, Object>> getDashboardStats(@PathVariable Long trainerId) {
        Map<String, Object> stats = new HashMap<>();
        stats.put("activeClients", colaborareService.getActiveClientsCount(trainerId));
        stats.put("pendingRequests", colaborareService.getPendingRequestsCount(trainerId));
        stats.put("classesCreated", clasaGroupService.countClassesByTrainer(trainerId));
        stats.put("upcomingClasses", clasaGroupService.getUpcomingClassesByTrainer(trainerId).size());
        stats.put("totalPlans", 0); // TODO: implement when plans are added
        return ResponseEntity.ok(stats);
    }

    @GetMapping("/trainer/{trainerId}/upcoming-classes")
    @PreAuthorize("@access.own(#trainerId)")
    public ResponseEntity<List<Map<String, Object>>> getUpcomingClasses(@PathVariable Long trainerId) {
        List<Map<String, Object>> classes = clasaGroupService.getUpcomingClassesByTrainer(trainerId).stream().map(clasa -> {
            Map<String, Object> dto = new HashMap<>();
            dto.put("id", clasa.getId());
            dto.put("tip", clasa.getTip());
            dto.put("dataOra", clasa.getDataOra().toString());
            dto.put("ora", clasa.getDataOra().format(DateTimeFormatter.ofPattern("HH:mm")));
            dto.put("date", clasa.getDataOra().toLocalDate().toString());
            dto.put("locuri", clasa.getCapacitateMaxima() - clasa.getLocuriDisponibile() + "/" + clasa.getCapacitateMaxima());
            dto.put("status", "Viitoare");
            return dto;
        }).toList();
        return ResponseEntity.ok(classes);
    }

    @GetMapping("/trainer/{trainerId}/classes-today")
    @PreAuthorize("@access.own(#trainerId)")
    public ResponseEntity<List<Map<String, Object>>> getClassesToday(@PathVariable Long trainerId) {
        List<Map<String, Object>> classes = clasaGroupService.getClasesByTrainerToday(trainerId).stream().map(clasa -> {
            Map<String, Object> dto = new HashMap<>();
            dto.put("id", clasa.getId());
            dto.put("tip", clasa.getTip());
            dto.put("ora", clasa.getDataOra().format(DateTimeFormatter.ofPattern("HH:mm")));
            dto.put("locuri", clasa.getCapacitateMaxima() - clasa.getLocuriDisponibile() + "/" + clasa.getCapacitateMaxima());
            dto.put("status", "Programat");
            return dto;
        }).toList();
        return ResponseEntity.ok(classes);
    }
}
