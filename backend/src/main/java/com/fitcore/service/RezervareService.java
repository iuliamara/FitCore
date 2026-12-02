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

import java.util.List;

@Service
public class RezervareService {
    @Autowired private com.fitcore.membership.MembershipEligibility eligibility;
    @Autowired private ResourceAccess access;
    @Autowired private BusinessRequests requests;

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

    public ReservationResponse createRezervare(ReservationRequest request) {
        Long clientId = access.requireRole("CLIENT");
        requests.validate(request);
        eligibility.require(clientId, com.fitcore.model.Entitlement.GROUP_CLASS_BOOKING);
        Long clasaId = request.getClasaId();
        var client = clientRepository.findById(clientId)
                .orElseThrow(ResourceAccess::denied);
        var clasa = clasaGroupRepository.findById(clasaId)
                .orElseThrow(TargetNotFoundException::new);

        boolean alreadyBooked = rezervareRepository.findByClientId(clientId).stream()
                .anyMatch(r -> r.getClasa().getId().equals(clasaId));
        if (alreadyBooked) {
            throw new BusinessRuleException("RESERVATION_ALREADY_EXISTS");
        }

        if (clasa.getLocuriDisponibile() == null || clasa.getLocuriDisponibile() <= 0) {
            throw new BusinessRuleException("CLASS_FULL");
        }

        clasa.setLocuriDisponibile(clasa.getLocuriDisponibile() - 1);
        clasaGroupRepository.save(clasa);

        Rezervare rezervare = new Rezervare();
        rezervare.setClient(client);
        rezervare.setClasa(clasa);
        rezervare.setStatus("activ");
        return ReservationResponse.from(rezervareRepository.save(rezervare));
    }

    public void cancelRezervare(Long id) {
        access.requireRole("CLIENT");
        Rezervare rezervare = rezervareRepository.findById(id)
                .orElseThrow(ResourceAccess::denied);
        access.requireOwn("CLIENT", rezervare.getClient().getId());

        var clasa = rezervare.getClasa();
        if (clasa != null) {
            clasa.setLocuriDisponibile((clasa.getLocuriDisponibile() == null ? 0 : clasa.getLocuriDisponibile()) + 1);
            clasaGroupRepository.save(clasa);
        }

        rezervareRepository.delete(rezervare);
    }
}
