package com.fitcore.service;

import com.fitcore.model.Antrenor;
import com.fitcore.model.Client;
import com.fitcore.model.Colaborare;
import com.fitcore.repository.ColaborareRepository;
import com.fitcore.repository.ClientRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

import static java.util.Arrays.asList;
import java.util.stream.Collectors;

@Service
public class ColaborareService {

    @Autowired
    private ColaborareRepository colaborareRepository;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private AntrenorService antrenorService;

    public List<Antrenor> getAllAntrenori() {
        return antrenorService.getAllAntrenori();
    }

    public Colaborare requestTrainer(Long clientId, Long trainerId) {
        // Nu mai anulam colaborările anterioare aici - doar când antrenorul acceptă

        Client client = clientRepository.findById(clientId)
                .orElseThrow(() -> new RuntimeException("Clientul nu a fost găsit."));

        Antrenor trainer = antrenorService.getAntrenorById(trainerId)
                .orElseThrow(() -> new RuntimeException("Antrenorul nu a fost găsit."));

        Colaborare colaborare = new Colaborare();
        colaborare.setClient(client);
        colaborare.setTrainer(trainer);
        colaborare.setStatus("pending");
        return colaborareRepository.save(colaborare);
    }

    public Optional<Colaborare> getActiveColaborare(Long clientId) {
        return colaborareRepository.findFirstByClientIdAndStatusOrderByCreatedAtDesc(clientId, "accepted");
    }

    public List<Colaborare> getPendingRequests(Long trainerId) {
        return colaborareRepository.findByTrainerIdAndStatus(trainerId, "pending");
    }

    public List<Colaborare> getActiveClients(Long trainerId) {
        return colaborareRepository.findByTrainerIdAndStatus(trainerId, "accepted");
    }

    public void acceptRequest(Long colaborareId) {
        Colaborare colaborare = colaborareRepository.findById(colaborareId)
                .orElseThrow(() -> new RuntimeException("Colaborarea nu a fost găsită."));

        // Anulam toate colaborările anterioare ale clientului (pending sau accepted)
        List<Colaborare> existingColaborari = colaborareRepository.findByClientIdAndStatusIn(colaborare.getClient().getId(), asList("pending", "accepted"));
        for (Colaborare collab : existingColaborari) {
            if (!collab.getId().equals(colaborareId)) {
                collab.setStatus("rejected");
                colaborareRepository.save(collab);
            }
        }

        colaborare.setStatus("accepted");
        colaborareRepository.save(colaborare);
    }

    public void rejectRequest(Long colaborareId) {
        Colaborare colaborare = colaborareRepository.findById(colaborareId)
                .orElseThrow(() -> new RuntimeException("Colaborarea nu a fost găsită."));
        colaborare.setStatus("rejected");
        colaborareRepository.save(colaborare);
    }
    public List<Long> getPendingAndAcceptedTrainerIds(Long clientId) {
        List<Colaborare> colaborari = colaborareRepository.findByClientIdAndStatusIn(clientId, asList("pending", "accepted"));
        return colaborari.stream()
                .filter(c -> c.getTrainer() != null)
                .map(c -> c.getTrainer().getId())
                .collect(Collectors.toList());
    }
    public long getActiveClientsCount(Long trainerId) {
        return colaborareRepository.findByTrainerIdAndStatus(trainerId, "accepted").size();
    }

    public long getPendingRequestsCount(Long trainerId) {
        return colaborareRepository.findByTrainerIdAndStatus(trainerId, "pending").size();
    }
}

