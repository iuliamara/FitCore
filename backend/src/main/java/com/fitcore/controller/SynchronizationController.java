package com.fitcore.controller;

import com.fitcore.membership.MembershipCatalogueEvents;
import com.fitcore.security.ResourceAccess;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
public class SynchronizationController {
    private final MembershipCatalogueEvents events;
    private final ResourceAccess access;

    public SynchronizationController(MembershipCatalogueEvents events, ResourceAccess access) {
        this.events = events;
        this.access = access;
    }

    @GetMapping(value = "/api/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> events(HttpSession session) {
        Long member = access.hasRole("CLIENT") ? access.currentId() : null;
        Long trainer = access.hasRole("ANTRENOR") ? access.currentId() : null;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Accel-Buffering", "no")
                .body(events.subscribe(session, member, trainer));
    }
}
