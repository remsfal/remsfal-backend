package de.remsfal.ticketing.entity.dto;

import java.util.Objects;
import java.util.UUID;
import jakarta.nosql.Embeddable;
import jakarta.nosql.Id;

@Embeddable
public class OrderBillingKey {

    @Id("issue_id")
    private UUID issueId;

    @Id("billing_id")
    private UUID billingId;

    public UUID getIssueId() {
        return issueId;
    }

    public void setIssueId(final UUID issueId) {
        this.issueId = issueId;
    }

    public UUID getBillingId() {
        return billingId;
    }

    public void setBillingId(final UUID billingId) {
        this.billingId = billingId;
    }

    public int hashCode() {
        return Objects.hash(issueId, billingId);
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof OrderBillingKey other)) {
            return false;
        }
        return Objects.equals(issueId, other.issueId)
            && Objects.equals(billingId, other.billingId);
    }

}
