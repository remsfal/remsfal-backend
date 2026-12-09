package de.remsfal.core.json.ticketing;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.model.ticketing.OrderBillingModel;
import de.remsfal.core.validation.PostValidation;
import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.PositiveOrZero;



import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import java.time.Instant;
import java.util.UUID;

@Immutable
@ImmutableStyle
@Schema(description = "An order billing submitted by a contractor for a COMPLETED order placement")
@JsonDeserialize(as = ImmutableOrderBillingJson.class)
@JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
public abstract class OrderBillingJson implements OrderBillingModel {
    
    @Null(groups = PostValidation.class)
    @Nullable
    @Schema(readOnly = true, description = "Unique ID of the order billing")
    @Override
    public abstract UUID getId();

    @Nullable
    @NotNull(groups = PostValidation.class)
    @NotBlank(groups = PostValidation.class)
    @Schema(description = "Invoice number assigned by the contractor")
    @Override
    public abstract String getInvoiceNumber();

    @Nullable
    @NotNull(groups = PostValidation.class)
    @Schema(description = "Date on which the invoice was issued")
    @Override
    public abstract Instant getInvoiceDate();

    @Nullable
    @NotNull(groups = PostValidation.class)
    @Positive
    @Schema(description = "Invoice amount including taxes")
    @Override
    public abstract Float getGrossAmount();

    @Nullable
    @Positive
    @NotNull(groups = PostValidation.class)
    @Schema(description = "Total invoice amount excluding taxes")
    @Override
    public abstract Float getNetAmount();

    @Nullable
    @Schema(readOnly = true, description = "currency code of all amounts")
    @Override
    public abstract String getCurrency();

    @Nullable
    @PositiveOrZero
    @Max(100)
    @Schema(description = "Early payment discount (Skonto) in percent if paid within the agreed period")
    @Override
    public abstract Float getEarlyPaymentDiscount();

    @Null(groups = PostValidation.class)
    @Nullable
    @Schema(readOnly = true, description = "Status of the billing: PAYMENT_EXPECTED, PAID")
    @Override
    public abstract BillingStatus getBillingStatus();
    
    @Nullable
    @Schema(description = "The ID of a previously uploaded invoice PDF")
    @Override
    public abstract UUID getInvoiceDocumentId();

    @Null(groups = PostValidation.class)
    @Nullable
    @Schema(readOnly = true, description = "ID of the issue the billed order belongs to")
    @Override
    public abstract UUID getIssueId();

    @Null(groups = PostValidation.class)
    @Nullable
    @Schema(readOnly = true, description = "ID of the order placement this billing refers to")
    @Override
    public abstract UUID getPlacementId();

    @Null(groups = PostValidation.class)
    @Nullable
    @Schema(readOnly = true, description = "ID of the project the issue belongs to")
    @Override
    public abstract UUID getProjectId();

    @Null(groups = PostValidation.class)
    @Nullable
    @Schema(readOnly = true, description = "ID of the contractor organization that submitted the billing")
    @Override
    public abstract UUID getOrganizationId();

    @Null(groups = PostValidation.class)
    @Nullable
    @Schema(readOnly = true, description = "ID of the contractor who carried out the order")
    @Override
    public abstract UUID getContractorId();

    @Nullable
    @Schema(readOnly = true, description = "Timestamp when the billing was submitted")
    @Override
    public abstract Instant getCreatedAt();

    @Nullable
    @Schema(readOnly = true, description = "Timestamp when the billing was modified")
    @Override
    public abstract Instant getModifiedAt();

    public static OrderBillingJson valueOf(final OrderBillingModel model) {
        return ImmutableOrderBillingJson.builder()
            .id(model.getId())
            .issueId(model.getIssueId())
            .placementId(model.getPlacementId())
            .billingStatus(model.getBillingStatus())
            .contractorId(model.getContractorId())
            .invoiceNumber(model.getInvoiceNumber())
            .invoiceDate(model.getInvoiceDate())
            .invoiceDocumentId(model.getInvoiceDocumentId())
            .grossAmount(model.getGrossAmount())
            .netAmount(model.getNetAmount())
            .currency(model.getCurrency())
            .earlyPaymentDiscount(model.getEarlyPaymentDiscount())
            .projectId(model.getProjectId())
            .organizationId(model.getOrganizationId())
            .createdAt(model.getCreatedAt())
            .modifiedAt(model.getModifiedAt())
            .build();
    }
    
}
