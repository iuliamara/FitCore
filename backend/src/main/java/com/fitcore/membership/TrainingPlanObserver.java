package com.fitcore.membership;

import com.fitcore.model.Exercitiu;
import com.fitcore.model.PlanAntrenament;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;
import java.util.HashSet;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Observes plan and exercise writes without adding a separate plan editing API. */
@Component
public class TrainingPlanObserver {
    private final ApplicationEventPublisher events;

    public TrainingPlanObserver(ApplicationEventPublisher events) { this.events = events; }

    @PostPersist
    @PostUpdate
    @PostRemove
    public void changed(Object entity) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) return;
        var plan = entity instanceof Exercitiu exercise ? exercise.getPlan() : (PlanAntrenament) entity;
        var change = new MembershipCatalogueEvents.PlanChanged(plan.getClient().getId(), plan.getAntrenor().getId());
        var notifications = TransactionSynchronizationManager.getSynchronizations().stream()
                .filter(Notifications.class::isInstance).map(Notifications.class::cast).findFirst().orElse(null);
        if (notifications == null) {
            notifications = new Notifications();
            TransactionSynchronizationManager.registerSynchronization(notifications);
        }
        // A plan and its exercises can flush together. Queue one invalidation per recipient pair.
        if (notifications.changes.add(change)) events.publishEvent(change);
    }

    private static class Notifications implements TransactionSynchronization {
        private final Set<MembershipCatalogueEvents.PlanChanged> changes = new HashSet<>();
    }
}
