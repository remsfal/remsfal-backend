package de.remsfal.core.model.ticketing;

import java.time.Instant;
import java.util.UUID;

import jakarta.annotation.Nullable;


public interface OrderBillingModel {

    enum BillingStatus {
        PAYMENT_EXPECTED,
        PAID
    }

    UUID getId();
    
    String getInvoiceNumber();
    
    Instant getInvoiceDate();

    Float getGrossAmount();

    Float getNetAmount();

    String getCurrency();

    @Nullable
    Float getEarlyPaymentDiscount();

    BillingStatus getBillingStatus();
    
    UUID getInvoiceDocumentId();

    UUID getIssueId();

    UUID getPlacementId();

    UUID getProjectId();

    UUID getOrganizationId();

    UUID getContractorId();

    Instant getCreatedAt();

    @Nullable
    Instant getModifiedAt();
}
