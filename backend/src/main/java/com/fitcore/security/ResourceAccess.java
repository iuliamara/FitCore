package com.fitcore.security;

import com.fitcore.repository.*;
import java.util.Objects;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component("access")
public class ResourceAccess {
    private final RezervareRepository reservations;
    private final ClasaGroupRepository classes;
    private final ColaborareRepository collaborations;
    public ResourceAccess(RezervareRepository reservations, ClasaGroupRepository classes, ColaborareRepository collaborations) {
        this.reservations = reservations; this.classes = classes; this.collaborations = collaborations;
    }
    public Long currentId() {
        var principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (!(principal instanceof FitCorePrincipal user)) throw new AccessDeniedException("Forbidden");
        return user.getId();
    }
    public boolean own(Long id) { return Objects.equals(currentId(), id); }
    public Long actor(Long claimedId) {
        Long id = currentId();
        if (claimedId != null && !Objects.equals(id, claimedId)) throw new AccessDeniedException("Forbidden");
        return id;
    }
    public boolean reservation(Long id) {
        return reservations.findById(id).map(r -> own(r.getClient().getId())).orElse(false);
    }
    public boolean trainingClass(Long id) {
        return classes.findById(id).map(c -> own(c.getTrainerId())).orElse(false);
    }
    public boolean collaboration(Long id) {
        return collaborations.findById(id).map(c -> own(c.getTrainer().getId())).orElse(false);
    }
}
