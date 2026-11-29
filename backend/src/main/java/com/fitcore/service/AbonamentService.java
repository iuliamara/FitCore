package com.fitcore.service;

import com.fitcore.dto.business.*;
import com.fitcore.model.TipAbonament;
import com.fitcore.model.AbonamentClient;
import com.fitcore.repository.*;
import com.fitcore.security.BusinessRequests;
import com.fitcore.security.ResourceAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.util.List;

@Service
public class AbonamentService {
    @Autowired private TipAbonamentRepository tipAbonamentRepository;
    @Autowired private AbonamentClientRepository abonamentClientRepository;
    @Autowired private ClientRepository clientRepository;
    @Autowired private ResourceAccess access;
    @Autowired private BusinessRequests requests;

    public List<OfferResponse> getAllTipuri() {
        access.currentId();
        return tipAbonamentRepository.findAll().stream().map(OfferResponse::from).toList();
    }
    public MembershipResponse activeazaAbonament(MembershipActivationRequest request) {
        Long clientId = access.requireRole("CLIENT");
        requests.validate(request);
        var client = clientRepository.findById(clientId).orElseThrow(ResourceAccess::denied);
        var offer = tipAbonamentRepository.findById(request.getTipId()).orElseThrow(TargetNotFoundException::new);
        // Existing activation algorithm; lifecycle/eligibility changes are outside this task.
        var active = abonamentClientRepository.findByClientIdAndEsteActivTrueOrderByDataActivareDesc(clientId);
        for (var membership : active) {
            membership.setEsteActiv(false);
            abonamentClientRepository.save(membership);
        }
        var membership = new AbonamentClient();
        membership.setClient(client); membership.setTip(offer);
        membership.setDataActivare(LocalDate.now());
        membership.setDataExpirare(LocalDate.now().plusDays(offer.getDurataZile()));
        membership.setEsteActiv(true);
        return MembershipResponse.from(abonamentClientRepository.save(membership));
    }
    public List<MembershipResponse> getAbonamenteClient(Long clientId) {
        access.requireOwn("CLIENT", clientId);
        return abonamentClientRepository.findByClientId(clientId).stream().map(MembershipResponse::from).toList();
    }
    public MembershipResponse getAbonamentActiv(Long clientId) {
        access.requireOwn("CLIENT", clientId);
        var memberships = abonamentClientRepository.findByClientIdAndEsteActivTrueOrderByDataActivareDesc(clientId);
        return memberships.isEmpty() ? null : MembershipResponse.from(memberships.get(0));
    }
    public OfferResponse updateTipAbonament(Long id, OfferRequest request) {
        access.requireRole("ADMIN");
        requests.id(id); requests.validate(request);
        var offer = tipAbonamentRepository.findById(id).orElseThrow(TargetNotFoundException::new);
        edit(offer, request);
        return OfferResponse.from(tipAbonamentRepository.save(offer));
    }
    public OfferResponse addTipAbonament(OfferRequest request) {
        access.requireRole("ADMIN");
        requests.validate(request);
        var offer = new TipAbonament();
        edit(offer, request); offer.setEsteActiv(true);
        return OfferResponse.from(tipAbonamentRepository.save(offer));
    }
    private void edit(TipAbonament offer, OfferRequest request) {
        offer.setDenumire(request.getDenumire()); offer.setPret(request.getPret());
        offer.setDurataZile(request.getDurataZile()); offer.setBeneficii(request.getBeneficii());
    }
    public OfferResponse activeazaTip(Long id) { return setActive(id, true); }
    public OfferResponse arhiveazaTip(Long id) { return setActive(id, false); }
    private OfferResponse setActive(Long id, boolean active) {
        access.requireRole("ADMIN"); requests.id(id);
        var offer = tipAbonamentRepository.findById(id).orElseThrow(TargetNotFoundException::new);
        offer.setEsteActiv(active);
        return OfferResponse.from(tipAbonamentRepository.save(offer));
    }
}
