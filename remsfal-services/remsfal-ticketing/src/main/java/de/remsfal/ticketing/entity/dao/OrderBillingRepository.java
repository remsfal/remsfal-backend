package de.remsfal.ticketing.entity.dao;

import de.remsfal.ticketing.entity.dto.OrderBillingEntity;
import de.remsfal.ticketing.entity.dto.OrderBillingKey;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.UUID;
import java.util.Optional;
import java.time.Instant;

@ApplicationScoped
public class OrderBillingRepository extends AbstractRepository<OrderBillingEntity, OrderBillingKey> {

    public OrderBillingEntity insert(final OrderBillingEntity entity) {
        Instant now = Instant.now();
        entity.setModifiedAt(now);
        if (entity.getCreatedAt() == null) {
            entity.setCreatedAt(now);
        }
        return template.insert(entity);
    }

    public OrderBillingEntity update(final OrderBillingEntity entity) {
        entity.setModifiedAt(Instant.now());
        return template.update(entity);
    }

    public List<OrderBillingEntity> findByIssueId(final UUID issueId) {
        return template.select(OrderBillingEntity.class).where(ISSUE_ID).eq(issueId).result();
    }

    public Optional<OrderBillingEntity> findByIssueIdAndPlacementId(final UUID issueId, final UUID placementId) {
        return findByIssueId(issueId).stream().filter(billing -> placementId.equals(billing.getPlacementId()))
            .findFirst();
    }
}
