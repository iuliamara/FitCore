package com.fitcore.service;

import com.fitcore.model.Rezervare;
import com.fitcore.dto.business.ReservationRequest;
import com.fitcore.dto.business.ReservationResponse;
import com.fitcore.security.BusinessRequests;
import com.fitcore.security.ResourceAccess;
import com.fitcore.repository.ClientRepository;
import com.fitcore.repository.ClasaGroupRepository;
import com.fitcore.repository.RezervareRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.fitcore.membership.MembershipCatalogueEvents.ClassesChanged;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

@Service
public class RezervareService {
    @Autowired private com.fitcore.membership.MembershipEligibility eligibility;
    @Autowired private ResourceAccess access;
    @Autowired private BusinessRequests requests;
    @Autowired private ApplicationEventPublisher events;

    @Autowired
    private RezervareRepository rezervareRepository;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private ClasaGroupRepository clasaGroupRepository;

    public List<ReservationResponse> getRezervariByUser(Long userId) {
        access.requireOwn("CLIENT", userId);
        return rezervareRepository.findByClientId(userId).stream().map(ReservationResponse::from).toList();
    }

    @Transactional
    public ReservationResponse createRezervare(ReservationRequest request) {
        Long clientId = access.requireRole("CLIENT");
        requests.validate(request);
        Long clasaId = request.getClasaId();
        clasaGroupRepository.lockForMutation(clasaId);
        eligibility.require(clientId, com.fitcore.model.Entitlement.GROUP_CLASS_BOOKING);
        var client = clientRepository.findById(clientId)
                .orElseThrow(ResourceAccess::denied);
        var clasa = clasaGroupRepository.findById(clasaId)
                .orElseThrow(TargetNotFoundException::new);

        if (rezervareRepository.existsByClientIdAndClasaId(clientId, clasaId)) {
            throw new BusinessRuleException("RESERVATION_ALREADY_EXISTS");
        }

        int remaining = Math.min(clasa.getLocuriDisponibile(),
                clasa.getCapacitateMaxima() - rezervareRepository.countByClasaId(clasaId));
        if (remaining <= 0) {
            throw new BusinessRuleException("CLASS_FULL");
        }

        clasa.setLocuriDisponibile(remaining - 1);
        clasaGroupRepository.saveAndFlush(clasa);

        Rezervare rezervare = new Rezervare();
        rezervare.setClient(client);
        rezervare.setClasa(clasa);
        rezervare.setStatus("activ");
        var response = ReservationResponse.from(rezervareRepository.save(rezervare));
        events.publishEvent(new ClassesChanged());
        return response;
    }

    @Transactional
    public void cancelRezervare(Long id) {
        Long clientId = access.requireRole("CLIENT");
        if (rezervareRepository.lockOwnedForMutation(id, clientId) == 0) throw ResourceAccess.denied();
        Rezervare rezervare = rezervareRepository.findById(id)
                .orElseThrow(ResourceAccess::denied);
        access.requireOwn("CLIENT", rezervare.getClient().getId());

        var clasa = rezervare.getClasa();
        int remaining = clasa.getCapacitateMaxima() - rezervareRepository.countByClasaId(clasa.getId()) + 1;
        clasa.setLocuriDisponibile(Math.max(0, Math.min(clasa.getLocuriDisponibile() + 1, remaining)));
        clasaGroupRepository.saveAndFlush(clasa);
        rezervareRepository.delete(rezervare);
        events.publishEvent(new ClassesChanged());
    }
}
