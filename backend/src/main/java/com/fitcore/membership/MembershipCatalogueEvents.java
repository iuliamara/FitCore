package com.fitcore.membership;

import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
public class MembershipCatalogueEvents {
    private final Set<SseEmitter> subscribers = ConcurrentHashMap.newKeySet();

    public record Changed() {}

    public SseEmitter subscribe() {
        var emitter = new SseEmitter(Duration.ofMinutes(5).toMillis());
        subscribers.add(emitter);
        emitter.onCompletion(() -> subscribers.remove(emitter));
        emitter.onTimeout(() -> { subscribers.remove(emitter); emitter.complete(); });
        emitter.onError(failure -> subscribers.remove(emitter));
        send(emitter, SseEmitter.event().comment("catalogue stream connected"));
        return emitter;
    }

    @EventListener
    public void catalogueChanged(Changed event) {
        for (var emitter : subscribers) {
            send(emitter, SseEmitter.event().name("catalogue-changed").data("refresh"));
        }
    }

    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException failure) {
            subscribers.remove(emitter);
            emitter.complete();
        }
    }
}
