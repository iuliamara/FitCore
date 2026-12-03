package com.fitcore.billing;

import com.fitcore.dto.business.*;
import com.fitcore.security.*;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/billing")
public class BillingController {
    private final BillingService billing;private final BillingWebhooks hooks;private final BusinessRequests requests;private final ResourceAccess access;
    public BillingController(BillingService billing,BillingWebhooks hooks,BusinessRequests requests,ResourceAccess access){this.billing=billing;this.hooks=hooks;this.requests=requests;this.access=access;}
    @Getter @Setter public static class CheckoutRequest extends BusinessRequest {
        @NotNull @Positive @JsonDeserialize(using=StrictScalars.Id.class) private Long offerId;
    }
    @Getter @Setter public static class MappingRequest extends BusinessRequest {
        @NotBlank @Pattern(regexp="prod_[A-Za-z0-9]+") @JsonDeserialize(using=StrictScalars.Text.class) private String productId;
        @NotBlank @Pattern(regexp="price_[A-Za-z0-9]+") @JsonDeserialize(using=StrictScalars.Text.class) private String priceId;
        @NotBlank @Pattern(regexp="day|week") @JsonDeserialize(using=StrictScalars.Text.class) private String interval;
        @NotNull @Min(1) @Max(365) @JsonDeserialize(using=StrictScalars.Count.class) private Integer intervalCount;
    }
    @GetMapping("/catalog") public Map<String,Object> catalog(){return billing.catalog();}
    @PostMapping("/checkout") public Map<String,Object> checkout(@RequestBody CheckoutRequest input){access.requireRole("CLIENT");requests.validate(input);return billing.checkout(input.getOfferId());}
    @PostMapping("/offers/{id}/mapping") public Map<String,Object> mapping(@PathVariable Long id,@RequestBody MappingRequest input){
        access.requireRole("ADMIN");requests.id(id);requests.validate(input);return billing.mapping(id,input.getProductId(),input.getPriceId(),input.getInterval(),input.getIntervalCount());
    }
    @GetMapping("/attempts/{id}") public Map<String,Object> status(@PathVariable String id){return billing.statusOwned(id);}
    @PostMapping("/attempts/{id}/refresh") public Map<String,Object> refresh(@PathVariable String id,@RequestBody(required=false) BusinessRequest ignored){return billing.refreshOwned(id);}
    @PostMapping("/events/{id}/retry") public Map<String,Object> retry(@PathVariable String id,@RequestBody(required=false) BusinessRequest ignored){access.requireRole("ADMIN");hooks.retry(id);return Map.of("retried",true);}
    @PostMapping("/webhooks/stripe") public Map<String,Object> webhook(@RequestBody String raw,@RequestHeader(name="Stripe-Signature",required=false) String signature){
        hooks.receive(raw,signature);return Map.of("received",true);
    }
}
