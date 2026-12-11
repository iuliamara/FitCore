package com.fitcore.service;

import com.fitcore.model.Antrenor;
import com.fitcore.dto.business.CoachingRequest;
import com.fitcore.security.BusinessRequests;
import com.fitcore.security.ResourceAccess;
import com.fitcore.model.Client;
import com.fitcore.model.Colaborare;
import com.fitcore.repository.ColaborareRepository;
import com.fitcore.repository.ClientRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.fitcore.membership.MembershipCatalogueEvents.CoachingChanged;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static java.util.Arrays.asList;
import java.util.stream.Collectors;

@Service
public class ColaborareService {
    @Autowired private com.fitcore.membership.MembershipEligibility eligibility;
    @Autowired private ResourceAccess access;
    @Autowired private BusinessRequests requests;
    @Autowired private ApplicationEventPublisher events;

    @Autowired
    private ColaborareRepository colaborareRepository;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private AntrenorService antrenorService;

    public List<Antrenor> getAllAntrenori() {
        access.currentId();
        return antrenorService.getAllAntrenori();
    }

    @Transactional
    public Colaborare requestTrainer(CoachingRequest request) {
        Long clientId = access.requireRole("CLIENT");
        requests.validate(request);
        eligibility.require(clientId, com.fitcore.model.Entitlement.PERSONAL_TRAINER_REQUEST);
        Long trainerId = request.getTrainerId();
        // Nu mai anulam colaborările anterioare aici - doar când antrenorul acceptă

        Client client = clientRepository.findById(clientId)
                .orElseThrow(ResourceAccess::denied);

        Antrenor trainer = antrenorService.getAntrenorById(trainerId)
                .orElseThrow(TargetNotFoundException::new);

        Colaborare colaborare = new Colaborare();
        colaborare.setClient(client);
        colaborare.setTrainer(trainer);
        colaborare.setStatus("pending");
        var saved = colaborareRepository.save(colaborare);
        events.publishEvent(new CoachingChanged(clientId, Set.of(trainerId)));
        return saved;
    }

    public Optional<Colaborare> getActiveColaborare(Long clientId) {
        access.requireOwn("CLIENT", clientId);
        return colaborareRepository.findFirstByClientIdAndStatusOrderByCreatedAtDesc(clientId, "accepted");
    }

    public List<Colaborare> getPendingRequests(Long trainerId) {
        access.requireOwn("ANTRENOR", trainerId);
        return colaborareRepository.findByTrainerIdAndStatus(trainerId, "pending");
    }

    public List<Colaborare> getActiveClients(Long trainerId) {
        access.requireOwn("ANTRENOR", trainerId);
        return colaborareRepository.findByTrainerIdAndStatus(trainerId, "accepted");
    }

    @Transactional
    public void acceptRequest(Long colaborareId) {
        Colaborare colaborare = ownedForMutation(colaborareId);
        if ("accepted".equals(colaborare.getStatus())) return;
        if (!"pending".equals(colaborare.getStatus())) throw new BusinessRuleException("RESOURCE_CONFLICT", 409);

        long member = colaborare.getClient().getId();
        // Capture every affected trainer before the bulk update removes competing assignments.
        var trainers = colaborareRepository.findByClientIdAndStatusIn(member, asList("pending", "accepted"))
                .stream().map(c -> c.getTrainer().getId()).collect(Collectors.toSet());
        colaborareRepository.rejectCompetingRequests(member, colaborareId);
        colaborare.setStatus("accepted");
        events.publishEvent(new CoachingChanged(member, trainers));
    }

    @Transactional
    public void rejectRequest(Long colaborareId) {
        var colaborare = ownedForMutation(colaborareId);
        if ("rejected".equals(colaborare.getStatus())) return;
        colaborare.setStatus("rejected");
        events.publishEvent(new CoachingChanged(colaborare.getClient().getId(), Set.of(colaborare.getTrainer().getId())));
    }

    private Colaborare ownedForMutation(Long id) {
        Long trainer = access.requireRole("ANTRENOR");
        if (colaborareRepository.lockOwnedForMutation(id, trainer) == 0) throw ResourceAccess.denied();
        return colaborareRepository.findById(id).orElseThrow(ResourceAccess::denied);
    }

    public List<Long> getPendingAndAcceptedTrainerIds(Long clientId) {
        access.requireOwn("CLIENT", clientId);
        List<Colaborare> colaborari = colaborareRepository.findByClientIdAndStatusIn(clientId, asList("pending", "accepted"));
        return colaborari.stream()
                .filter(c -> c.getTrainer() != null)
                .map(c -> c.getTrainer().getId())
                .collect(Collectors.toList());
    }
    public long getActiveClientsCount(Long trainerId) {
        access.requireOwn("ANTRENOR", trainerId);
        return colaborareRepository.findByTrainerIdAndStatus(trainerId, "accepted").size();
    }

    public long getPendingRequestsCount(Long trainerId) {
        access.requireOwn("ANTRENOR", trainerId);
        return colaborareRepository.findByTrainerIdAndStatus(trainerId, "pending").size();
    }
}

