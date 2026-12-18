package de.remsfal.ticketing.entity.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class OrderBillingKeyTest {

    @Test
    void testGettersAndSetters() {
        final UUID issueId = UUID.randomUUID();
        final UUID billingId = UUID.randomUUID();

        final OrderBillingKey key = new OrderBillingKey();
        key.setIssueId(issueId);
        key.setBillingId(billingId);

        assertEquals(issueId, key.getIssueId());
        assertEquals(billingId, key.getBillingId());
    }

    @Test
    void testEqualsAndHashCode_sameValues() {
        final UUID issueId = UUID.randomUUID();
        final UUID billingId = UUID.randomUUID();

        final OrderBillingKey first = new OrderBillingKey();
        first.setIssueId(issueId);
        first.setBillingId(billingId);
        final OrderBillingKey second = new OrderBillingKey();
        second.setIssueId(issueId);
        second.setBillingId(billingId);

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }

    @Test
    void testEquals_differentBillingId() {
        final UUID issueId = UUID.randomUUID();

        final OrderBillingKey first = new OrderBillingKey();
        first.setIssueId(issueId);
        first.setBillingId(UUID.randomUUID());
        final OrderBillingKey second = new OrderBillingKey();
        second.setIssueId(issueId);
        second.setBillingId(UUID.randomUUID());

        assertNotEquals(first, second);
    }

}
