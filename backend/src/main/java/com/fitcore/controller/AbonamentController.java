package com.fitcore.controller;

import com.fitcore.dto.business.*;
import com.fitcore.membership.MembershipCatalogueEvents;
import com.fitcore.security.ResourceAccess;
import com.fitcore.service.AbonamentService;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/abonamente")
public class AbonamentController {
    private final AbonamentService service;
    private final MembershipCatalogueEvents catalogueEvents;
    private final ResourceAccess access;
    public AbonamentController(AbonamentService service, MembershipCatalogueEvents catalogueEvents, ResourceAccess access) {
        this.service = service;
        this.catalogueEvents = catalogueEvents;
        this.access = access;
    }
    @GetMapping("/tipuri")
    public List<OfferResponse> getTipuri() { return service.getAllTipuri(); }
    @GetMapping(value = "/tipuri/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> catalogueEvents(HttpSession session) {
        Long member = access.hasRole("CLIENT") ? access.currentId() : null;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Accel-Buffering", "no")
                .body(catalogueEvents.subscribe(session, member, null));
    }
    @GetMapping("/client/{clientId}/activ")
    public ResponseEntity<MembershipResponse> getAbonamentActiv(@PathVariable Long clientId) {
        var membership = service.getAbonamentActiv(clientId);
        return membership == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(membership);
    }
    @PostMapping("/activeaza")
    public MembershipResponse activate(@RequestBody MembershipActivationRequest request) {
        return service.activeazaAbonament(request);
    }
    // Compatibility alias above is subject to the same local-only guard. Remove with real billing.
    @PostMapping("/local/acquire")
    public ResponseEntity<MembershipResponse> acquireLocal(@RequestBody MembershipActivationRequest request) {
        return ResponseEntity.status(201).body(service.activeazaAbonament(request));
    }
    @PostMapping("/local/replace")
    public ResponseEntity<MembershipResponse> replaceLocal(@RequestBody MembershipReplacementRequest request) {
        return ResponseEntity.status(201).body(service.replaceLocal(request));
    }
    @PostMapping("/local/renew")
    public ResponseEntity<MembershipResponse> renewLocal(@RequestBody MembershipTransitionRequest request) {
        return ResponseEntity.status(201).body(service.renewLocal(request));
    }
    @PostMapping("/local/end")
    public MembershipResponse endLocal(@RequestBody MembershipTransitionRequest request) { return service.endLocal(request); }
    @GetMapping("/client/{clientId}/istoric")
    public List<MembershipResponse> history(@PathVariable Long clientId) { return service.getAbonamenteClient(clientId); }
    @GetMapping("/client/{clientId}/eligibilitate")
    public EligibilityResponse eligibility(@PathVariable Long clientId) { return service.getEligibility(clientId); }
    @PostMapping("/checkout")
    public Map<String, String> checkout(@RequestBody MembershipActivationRequest request) {
        return Map.of("url", service.checkout(request));
    }
    @GetMapping("/checkout/status")
    public ResponseEntity<com.fitcore.stripe.StripeCheckoutService.CheckoutStatus> checkoutStatus() {
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore()).body(service.checkoutStatus());
    }
    @PostMapping("/checkout/cancel")
    public ResponseEntity<Void> cancelCheckout() {
        service.cancelCheckout();
        return ResponseEntity.noContent().build();
    }
    @PostMapping("/subscription/cancel")
    public ResponseEntity<com.fitcore.stripe.StripeCheckoutService.CheckoutStatus> cancelSubscription(
            @RequestBody MembershipTransitionRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.cancelSubscription(request));
    }
    @PostMapping
    public OfferResponse add(@RequestBody OfferRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String operationId) {
        return service.addTipAbonament(request, operationId);
    }
    @PostMapping("/{id}/stripe/provision")
    public OfferResponse provisionExisting(@PathVariable Long id) {
        return service.provisionExisting(id);
    }
    @PutMapping("/{id}")
    public OfferResponse update(@PathVariable Long id, @RequestBody OfferRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String operationId) {
        return service.updateTipAbonament(id, request, operationId);
    }
    @PutMapping("/{id}/activeaza")
    public OfferResponse reactivate(@PathVariable Long id, @RequestBody(required = false) BusinessRequest ignored,
            @RequestHeader(name = "Idempotency-Key", required = false) String operationId) {
        return service.setActive(id, true, operationId);
    }
    @PutMapping("/{id}/arhiveaza")
    public OfferResponse archive(@PathVariable Long id, @RequestBody(required = false) BusinessRequest ignored,
            @RequestHeader(name = "Idempotency-Key", required = false) String operationId) {
        return service.setActive(id, false, operationId);
    }
}
