package com.fitcore.service;

import com.fitcore.dto.business.*;
import com.fitcore.membership.*;
import com.fitcore.model.*;
import com.fitcore.model.AbonamentClient.*;
import com.fitcore.repository.*;
import com.fitcore.security.BusinessRequests;
import com.fitcore.security.ResourceAccess;
import com.fitcore.stripe.StripeOfferProvisioning;
import com.fitcore.stripe.StripeCheckoutService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AbonamentService {
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.context.ApplicationEventPublisher events;
    private final TipAbonamentRepository offers;
    private final AbonamentClientRepository memberships;
    private final ClientRepository clients;
    private final ResourceAccess access;
    private final BusinessRequests requests;
    private final MembershipEligibility eligibility;
    private final LocalMembershipPolicy local;
    private final Clock clock;
    private final StripeOfferProvisioning provisioning;
    private final StripeCheckoutService checkout;
    public AbonamentService(TipAbonamentRepository offers, AbonamentClientRepository memberships, ClientRepository clients,
            ResourceAccess access, BusinessRequests requests, MembershipEligibility eligibility, LocalMembershipPolicy local,
            Clock clock, StripeOfferProvisioning provisioning, StripeCheckoutService checkout) {
        this.offers=offers; this.memberships=memberships; this.clients=clients; this.access=access;
        this.requests=requests; this.eligibility=eligibility; this.local=local; this.clock=clock;
        this.provisioning = provisioning;
        this.checkout = checkout;
    }
    @Transactional(readOnly=true)
    public List<OfferResponse> getAllTipuri() {
        access.currentId();
        boolean admin=access.hasRole("ADMIN");
        Set<Long> ready = access.hasRole("CLIENT") ? checkout.readyOfferIds() : Set.of();
        return offers.findAll().stream().filter(o->admin || o.disponibil())
                .map(offer -> OfferResponse.from(offer, ready.contains(offer.getId()))).toList();
    }
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public String checkout(MembershipActivationRequest request) {
        access.requireRole("CLIENT"); requests.validate(request);
        return checkout.start(request.getTipId());
    }
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void cancelCheckout() { checkout.cancel(); }
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public StripeCheckoutService.CheckoutStatus checkoutStatus() { return checkout.status(); }
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public StripeCheckoutService.CheckoutStatus cancelSubscription(MembershipTransitionRequest request) {
        access.requireRole("CLIENT");
        return checkout.cancelSubscription(requests.validate(request).getMembershipId());
    }
    public MembershipResponse activeazaAbonament(MembershipActivationRequest request) {
        Long client=access.requireRole("CLIENT"); requests.validate(request); local.requireEnabled();
        checkout.requireNoCheckout(client);
        var offer=available(request.getTipId());
        long now=clock.millis();
        if (eligibility.history(client).stream().anyMatch(m->m.getStare()==Stare.OPEN && m.getExpiraLa()>now))
            throw new MembershipException(409,"MEMBERSHIP_ALREADY_EXISTS");
        return grant(client,offer,now,null,now);
    }
    public MembershipResponse replaceLocal(MembershipReplacementRequest request) {
        Long client=access.requireRole("CLIENT"); requests.validate(request); local.requireEnabled();
        checkout.requireNoCheckout(client);
        var old=ownedLocal(client,request.getMembershipId());
        long now=clock.millis();
        if (!MembershipEligibility.valid(old,now) || memberships.existsByPredecessorId(old.getId()))
            throw new MembershipException(409,"MEMBERSHIP_TRANSITION_CONFLICT");
        var offer=available(request.getTipId());
        if (old.getTip().getId().equals(offer.getId())) throw new MembershipException(409,"MEMBERSHIP_SAME_OFFER");
        old.setStare(Stare.REPLACED); old.setIncheiatLa(now); memberships.saveAndFlush(old);
        return grant(client,offer,now,old.getId(),now);
    }
    public MembershipResponse renewLocal(MembershipTransitionRequest request) {
        Long client=access.requireRole("CLIENT"); requests.validate(request); local.requireEnabled();
        checkout.requireNoCheckout(client);
        var old=ownedLocal(client,request.getMembershipId()); long now=clock.millis();
        if (old.getStare()!=Stare.OPEN || old.getInceputLa()>now || memberships.existsByPredecessorId(old.getId()))
            throw new MembershipException(409,"MEMBERSHIP_TRANSITION_CONFLICT");
        return grant(client,available(old.getTip().getId()),Math.max(now,old.getExpiraLa()),old.getId(),now);
    }
    public MembershipResponse endLocal(MembershipTransitionRequest request) {
        Long client=access.requireRole("CLIENT"); requests.validate(request); local.requireEnabled();
        var old=ownedLocal(client,request.getMembershipId()); long now=clock.millis();
        checkout.requireNoCheckout(client);
        if (old.getStare()!=Stare.OPEN || old.getInceputLa()>now || memberships.existsByPredecessorId(old.getId()))
            throw new MembershipException(409,"MEMBERSHIP_TRANSITION_CONFLICT");
        old.setStare(Stare.ENDED); old.setIncheiatLa(Math.min(now,old.getExpiraLa()));
        var response = MembershipResponse.from(memberships.saveAndFlush(old),now);
        events.publishEvent(new MembershipCatalogueEvents.MembershipChanged(client));
        return response;
    }
    private AbonamentClient ownedLocal(Long client,Long id) {
        var membership=memberships.findById(id).orElseThrow(ResourceAccess::denied);
        if (!membership.getClient().getId().equals(client)) throw ResourceAccess.denied();
        if (membership.getSursa() == Sursa.STRIPE) throw new MembershipException(409,"STRIPE_MEMBERSHIP_MANAGED");
        return membership;
    }
    private TipAbonament available(Long id) {
        var offer=offers.findById(id).orElseThrow(TargetNotFoundException::new);
        if (!offer.disponibil()) throw new MembershipException(409,"OFFER_UNAVAILABLE");
        return offer;
    }
    private MembershipResponse grant(Long clientId,TipAbonament offer,long start,Long predecessor,long now) {
        var client=clients.findById(clientId).orElseThrow(ResourceAccess::denied);
        long end;
        try { end=Math.addExact(start,Duration.ofDays(offer.getDurataZile()).toMillis()); }
        catch (ArithmeticException failure) { throw new MembershipException(409,"MEMBERSHIP_TRANSITION_CONFLICT"); }
        var membership=AbonamentClient.capture(client,offer,start,end,now,Sursa.LOCAL_SIMULATION);
        membership.setPredecessorId(predecessor);
        var response = MembershipResponse.from(memberships.saveAndFlush(membership),now);
        events.publishEvent(new MembershipCatalogueEvents.MembershipChanged(clientId));
        return response;
    }
    @Transactional(readOnly=true)
    public List<MembershipResponse> getAbonamenteClient(Long client) {
        access.requireOwn("CLIENT",client); long now=clock.millis();
        return eligibility.history(client).stream().map(m->MembershipResponse.from(m,now)).toList();
    }
    @Transactional(readOnly=true)
    public MembershipResponse getAbonamentActiv(Long client) {
        access.requireOwn("CLIENT",client);
        var membership=eligibility.current(client);
        return membership==null ? null : MembershipResponse.from(membership,clock.millis());
    }
    @Transactional(readOnly=true)
    public EligibilityResponse getEligibility(Long client) {
        access.requireOwn("CLIENT",client);
        var decision=eligibility.evaluate(client,null); var membership=decision.membership();
        return new EligibilityResponse(decision.eligible(),membership==null ? null : membership.getId(),
                membership==null ? Set.of() : Set.copyOf(membership.getEntitlements()),decision.reason(),Instant.now(clock),
                local.enabled(), local.stripeEnabled() ? Boolean.TRUE : null);
    }
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OfferResponse updateTipAbonament(Long id,OfferRequest request,String operationId) {
        access.requireRole("ADMIN"); requests.id(id); requests.validate(request);
        return provisioning.updateExisting(id, operationId, null, offer -> edit(offer,request));
    }
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OfferResponse addTipAbonament(OfferRequest request, String operationId) {
        access.requireRole("ADMIN"); requests.validate(request);
        var offer=new TipAbonament(); offer.setCreatLa(clock.millis()); edit(offer,request);
        return provisioning.create(offer, operationId);
    }
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OfferResponse provisionExisting(Long id) {
        access.requireRole("ADMIN"); requests.id(id);
        return provisioning.provisionExisting(id);
    }
    private void edit(TipAbonament offer,OfferRequest request) {
        offer.setDenumire(request.getDenumire().strip()); offer.setPretBani(request.getPretBani()); offer.setMoneda(request.getMoneda());
        offer.setDurataZile(request.getDurataZile()); offer.setBeneficii(request.getBeneficii());
        offer.setEntitlements(new java.util.HashSet<>(request.getEntitlements())); offer.setTermeniConfirmati(true); offer.setModificatLa(clock.millis());
    }
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OfferResponse setActive(Long id,boolean active,String operationId) {
        access.requireRole("ADMIN"); requests.id(id);
        return provisioning.updateExisting(id, operationId, active, offer -> {
            if (active && (!Boolean.TRUE.equals(offer.getTermeniConfirmati()) || offer.getPretBani()<=0 || offer.getEntitlements().isEmpty()))
                throw new MembershipException(409,"OFFER_REVIEW_REQUIRED");
            offer.setEsteActiv(active); offer.setModificatLa(clock.millis());
        });
    }
}
