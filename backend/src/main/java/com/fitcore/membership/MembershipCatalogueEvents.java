package com.fitcore.membership;

import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
public class MembershipCatalogueEvents {
    private final Set<Subscriber> subscribers = ConcurrentHashMap.newKeySet();

    public record Changed() {}
    public record MembershipChanged(long member) {}
    public record ClassesChanged() {}
    public record CoachingChanged(long member, Set<Long> trainers) {
        public CoachingChanged { trainers = Set.copyOf(trainers); }
    }
    public record PlanChanged(long member, long trainer) {}
    public record AdminChanged() {}

    public SseEmitter subscribe(HttpSession session, Long member, Long trainer) {
        var emitter = new SseEmitter(Duration.ofMinutes(5).toMillis());
        var subscriber = new Subscriber(emitter, member, trainer, session,
                SecurityContextHolder.getContext().getAuthentication());
        subscribers.add(subscriber);
        emitter.onCompletion(() -> subscribers.remove(subscriber));
        emitter.onTimeout(() -> { subscribers.remove(subscriber); emitter.complete(); });
        emitter.onError(failure -> subscribers.remove(subscriber));
        send(subscriber, SseEmitter.event().comment("catalogue stream connected"));
        return emitter;
    }

    @EventListener
    public void catalogueChanged(Changed event) {
        for (var subscriber : subscribers) {
            if (subscriber.trainer() == null) {
                send(subscriber, SseEmitter.event().name("catalogue-changed").data("refresh"));
            }
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void membershipChanged(MembershipChanged event) {
        for (var subscriber : subscribers) {
            if (subscriber.member() != null && subscriber.member() == event.member()) {
                send(subscriber, SseEmitter.event().name("membership-changed").data("refresh"));
            }
        }
        refreshAdministrators();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void classesChanged(ClassesChanged event) {
        for (var subscriber : subscribers) {
            send(subscriber, SseEmitter.event().name("classes-changed").data("refresh"));
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void coachingChanged(CoachingChanged event) {
        for (var subscriber : subscribers) {
            if ((subscriber.member() != null && subscriber.member() == event.member())
                    || (subscriber.trainer() != null && event.trainers().contains(subscriber.trainer()))) {
                send(subscriber, SseEmitter.event().name("coaching-changed").data("refresh"));
            }
        }
        refreshAdministrators();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void planChanged(PlanChanged event) {
        for (var subscriber : subscribers) {
            if ((subscriber.member() != null && subscriber.member() == event.member())
                    || (subscriber.trainer() != null && subscriber.trainer() == event.trainer())) {
                send(subscriber, SseEmitter.event().name("plan-changed").data("refresh"));
            }
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void adminChanged(AdminChanged event) { refreshAdministrators(); }

    private void refreshAdministrators() {
        for (var subscriber : subscribers) {
            if (subscriber.authentication().getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) {
                send(subscriber, SseEmitter.event().name("admin-changed").data("refresh"));
            }
        }
    }

    private void send(Subscriber subscriber, SseEmitter.SseEventBuilder event) {
        try {
            var context = subscriber.session().getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
            // Logout and switching accounts must also revoke an already-open stream.
            if (!(context instanceof SecurityContext security)
                    || security.getAuthentication() != subscriber.authentication()) {
                subscribers.remove(subscriber);
                subscriber.emitter().complete();
                return;
            }
            subscriber.emitter().send(event);
        } catch (IOException | IllegalStateException failure) {
            subscribers.remove(subscriber);
            subscriber.emitter().complete();
        }
    }

    private record Subscriber(SseEmitter emitter, Long member, Long trainer, HttpSession session,
            Authentication authentication) {}
}
