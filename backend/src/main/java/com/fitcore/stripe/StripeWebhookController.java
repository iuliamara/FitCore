package com.fitcore.stripe;

import com.fitcore.membership.MembershipException;
import com.fitcore.web.BillingRoutes;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StripeWebhookController {
    private static final int MAX_BYTES = 256 * 1024;
    private final StripeMembershipFulfillment fulfillment;

    StripeWebhookController(StripeMembershipFulfillment fulfillment) { this.fulfillment = fulfillment; }

    @PostMapping(BillingRoutes.STRIPE_WEBHOOK)
    public ResponseEntity<Void> receive(HttpServletRequest request, @RequestHeader(value = "Stripe-Signature", required = false) String signature)
            throws IOException {
        if (signature == null) throw new MembershipException(400, "STRIPE_WEBHOOK_INVALID_SIGNATURE");
        byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1);
        if (body.length > MAX_BYTES) throw new MembershipException(413, "STRIPE_WEBHOOK_BODY_TOO_LARGE");
        fulfillment.accept(body, signature);
        return ResponseEntity.noContent().build();
    }
}
