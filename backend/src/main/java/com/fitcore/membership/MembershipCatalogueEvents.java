package com.fitcore.membership;

import com.fitcore.security.ResourceAccess;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
public class MembershipCatalogueEvents {
    private final Set<Subscriber> subscribers = ConcurrentHashMap.newKeySet();
    private final ResourceAccess access;

    public MembershipCatalogueEvents(ResourceAccess access) { this.access = access; }

    public record Changed() {}
    public record MembershipChanged(long member) {}

    public SseEmitter subscribe(HttpSession session) {
        var emitter = new SseEmitter(Duration.ofMinutes(5).toMillis());
        var subscriber = new Subscriber(emitter, access.hasRole("CLIENT") ? access.currentId() : null, session);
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
            send(subscriber, SseEmitter.event().name("catalogue-changed").data("refresh"));
        }
    }

    @TransactionalEventListener
    public void membershipChanged(MembershipChanged event) {
        for (var subscriber : subscribers) {
            if (subscriber.member() != null && subscriber.member() == event.member()) {
                send(subscriber, SseEmitter.event().name("membership-changed").data("refresh"));
            }
        }
    }

    private void send(Subscriber subscriber, SseEmitter.SseEventBuilder event) {
        try {
            subscriber.session().getLastAccessedTime(); // An invalidated login must stop receiving events.
            subscriber.emitter().send(event);
        } catch (IOException | IllegalStateException failure) {
            subscribers.remove(subscriber);
            subscriber.emitter().complete();
        }
    }

    private record Subscriber(SseEmitter emitter, Long member, HttpSession session) {}
}
