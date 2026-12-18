package de.remsfal.ticketing.entity.dto;

import java.time.Instant;

import java.util.Optional;
import java.util.UUID;

import de.remsfal.common.util.UUIDv7;
import de.remsfal.core.model.ticketing.OrderBillingModel;
import jakarta.nosql.Column;
import jakarta.nosql.Entity;
import jakarta.nosql.Id;

@Entity("order_billings")
public class OrderBillingEntity extends AbstractEntity implements OrderBillingModel {

    @Id
    private OrderBillingKey key;
    
    @Column("invoice_number")
    private String invoiceNumber;

    @Column("invoice_date")
    private Instant invoiceDate;

    @Column("gross_amount")
    private Float grossAmount;

    @Column("net_amount")
    private Float netAmount;

    @Column("currency")
    private String currency;

    @Column("early_payment_discount")
    private Float earlyPaymentDiscount;

    @Column("status")
    private String billingStatus;

    @Column("invoice_document_id")
    private UUID invoiceDocumentId;
    
    @Column("placement_id")
    private UUID placementId;

    @Column("project_id")
    private UUID projectId;

    @Column("organization_id")
    private UUID organizationId;

    @Column("contractor_id")
    private UUID contractorId;

    @Override
    public UUID getIssueId() {
        return Optional.ofNullable(key)
            .map(OrderBillingKey::getIssueId)
            .orElse(null);
    }

    @Override
    public UUID getId() {
        return getBillingId();
    }

    public UUID getBillingId() {
        return Optional.ofNullable(key)
            .map(OrderBillingKey::getBillingId)
            .orElse(null);
    }

    public void setIssueId(final UUID issueId) {
        if (this.key == null) {
            this.key = new OrderBillingKey();
        }
        this.key.setIssueId(issueId);
    }

    public void generateId() {
        if (this.key == null) {
            this.key = new OrderBillingKey();
        }
        if (this.key.getBillingId() == null) {
            this.key.setBillingId(UUIDv7.randomUUID());
        }
    }

    public OrderBillingKey getKey() {
        return key;
    }

    public void setKey(final OrderBillingKey key) {
        this.key = key;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public void setInvoiceNumber(final String invoiceNumber) {
        this.invoiceNumber = invoiceNumber;
    }

    public Instant getInvoiceDate() {
        return invoiceDate;
    }

    public void setInvoiceDate(final Instant invoiceDate) {
        this.invoiceDate = invoiceDate;
    }

    public Float getGrossAmount() {
        return grossAmount;
    }

    public void setGrossAmount(final Float grossAmount) {
        this.grossAmount = grossAmount;
    }

    public Float getNetAmount() {
        return netAmount;
    }

    public void setNetAmount(final Float netAmount) {
        this.netAmount = netAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(final String currency) {
        this.currency = currency;
    }

    public Float getEarlyPaymentDiscount() {
        return earlyPaymentDiscount;
    }

    public void setEarlyPaymentDiscount(final Float earlyPaymentDiscount) {
        this.earlyPaymentDiscount = earlyPaymentDiscount;
    }

    @Override
    public BillingStatus getBillingStatus() {
        return billingStatus != null ? BillingStatus.valueOf(billingStatus) : null;
    }

    public void setBillingStatus(final BillingStatus billingStatus) {
        this.billingStatus = billingStatus != null ? billingStatus.name() : null;
    }

    public void setBillingStatus(final String billingStatus) {
        this.billingStatus = billingStatus;
    }

    public UUID getInvoiceDocumentId() {
        return invoiceDocumentId;
    }

    public void setInvoiceDocumentId(final UUID invoiceDocumentId) {
        this.invoiceDocumentId = invoiceDocumentId;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public void setProjectId(final UUID projectId) {
        this.projectId = projectId;
    }

    public UUID getContractorId() {
        return contractorId;
    }

    public void setContractorId(final UUID contractorId) {
        this.contractorId = contractorId;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public void setOrganizationId(final UUID organizationId) {
        this.organizationId = organizationId;
    }

    public UUID getPlacementId() {
        return placementId;
    }

    public void setPlacementId(final UUID placementId) {
        this.placementId = placementId;
    }

}
