package de.remsfal.ticketing.entity.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import de.remsfal.core.json.ticketing.OrderBillingJson;
import de.remsfal.core.model.ticketing.OrderBillingModel.BillingStatus;

class OrderBillingEntityTest {

    @Test
    void testKeyFields_nullWithoutKey() {
        final OrderBillingEntity entity = new OrderBillingEntity();

        assertNull(entity.getKey());
        assertNull(entity.getIssueId());
        assertNull(entity.getId());
    }

    @Test
    void testSetIssueId_createsKey() {
        final UUID issueId = UUID.randomUUID();
        final OrderBillingEntity entity = new OrderBillingEntity();

        entity.setIssueId(issueId);

        assertNotNull(entity.getKey());
        assertEquals(issueId, entity.getIssueId());
        assertNull(entity.getId());
    }

    @Test
    void testGenerateId_keepsExistingId() {
        final OrderBillingEntity entity = new OrderBillingEntity();

        entity.generateId();
        final UUID firstId = entity.getId();
        entity.generateId();

        assertNotNull(firstId);
        assertEquals(firstId, entity.getId());
        assertEquals(firstId, entity.getBillingId());
    }

    @Test
    void testBillingStatus_roundTrip() {
        final OrderBillingEntity entity = new OrderBillingEntity();

        entity.setBillingStatus(BillingStatus.PAID);
        assertEquals(BillingStatus.PAID, entity.getBillingStatus());

        entity.setBillingStatus((BillingStatus) null);
        assertNull(entity.getBillingStatus());
    }

    @Test
    void testGettersAndSetters() {
        final UUID placementId = UUID.randomUUID();
        final UUID projectId = UUID.randomUUID();
        final UUID organizationId = UUID.randomUUID();
        final UUID contractorId = UUID.randomUUID();
        final UUID documentId = UUID.randomUUID();
        final Instant invoiceDate = Instant.parse("2026-12-01T00:00:00Z");

        final OrderBillingEntity entity = new OrderBillingEntity();
        entity.setPlacementId(placementId);
        entity.setProjectId(projectId);
        entity.setOrganizationId(organizationId);
        entity.setContractorId(contractorId);
        entity.setInvoiceNumber("RE-2026-0042");
        entity.setInvoiceDate(invoiceDate);
        entity.setNetAmount(100.0f);
        entity.setGrossAmount(119.0f);
        entity.setCurrency("EUR");
        entity.setEarlyPaymentDiscount(2.0f);
        entity.setInvoiceDocumentId(documentId);

        assertEquals(placementId, entity.getPlacementId());
        assertEquals(projectId, entity.getProjectId());
        assertEquals(organizationId, entity.getOrganizationId());
        assertEquals(contractorId, entity.getContractorId());
        assertEquals("RE-2026-0042", entity.getInvoiceNumber());
        assertEquals(invoiceDate, entity.getInvoiceDate());
        assertEquals(100.0f, entity.getNetAmount());
        assertEquals(119.0f, entity.getGrossAmount());
        assertEquals("EUR", entity.getCurrency());
        assertEquals(2.0f, entity.getEarlyPaymentDiscount());
        assertEquals(documentId, entity.getInvoiceDocumentId());
    }

    @Test
    void testValueOf_mapsEntityToJson() {
        final UUID issueId = UUID.randomUUID();
        final UUID placementId = UUID.randomUUID();
        final UUID organizationId = UUID.randomUUID();

        final OrderBillingEntity entity = new OrderBillingEntity();
        entity.setIssueId(issueId);
        entity.generateId();
        entity.setPlacementId(placementId);
        entity.setOrganizationId(organizationId);
        entity.setInvoiceNumber("RE-2026-0042");
        entity.setNetAmount(100.0f);
        entity.setGrossAmount(119.0f);
        entity.setCurrency("EUR");
        entity.setBillingStatus(BillingStatus.PAYMENT_EXPECTED);

        final OrderBillingJson json = OrderBillingJson.valueOf(entity);

        assertEquals(entity.getId(), json.getId());
        assertEquals(issueId, json.getIssueId());
        assertEquals(placementId, json.getPlacementId());
        assertEquals(organizationId, json.getOrganizationId());
        assertEquals("RE-2026-0042", json.getInvoiceNumber());
        assertEquals(100.0f, json.getNetAmount());
        assertEquals(119.0f, json.getGrossAmount());
        assertEquals("EUR", json.getCurrency());
        assertEquals(BillingStatus.PAYMENT_EXPECTED, json.getBillingStatus());
    }

}
