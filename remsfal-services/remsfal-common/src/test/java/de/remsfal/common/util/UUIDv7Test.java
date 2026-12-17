package de.remsfal.common.util;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UUIDv7Test {

    @Test
    void randomUUID_hasVersion7AndRfcVariant() {
        UUID uuid = UUIDv7.randomUUID();
        assertEquals(7, uuid.version());
        assertEquals(2, uuid.variant());
    }

    @Test
    void randomUUID_isStrictlyMonotonicWithinSameMillisecond() {
        // far more than 4096 UUIDs, so several land in the same millisecond and the sequence overflows
        UUID previous = UUIDv7.randomUUID();
        for (int i = 0; i < 100_000; i++) {
            UUID next = UUIDv7.randomUUID();
            assertTrue(previous.compareTo(next) < 0, previous + " must be smaller than " + next);
            assertEquals(7, next.version());
            previous = next;
        }
    }

    @Test
    void extractTimestamp_returnsCreationTime() {
        long before = System.currentTimeMillis();
        long timestamp = UUIDv7.extractTimestamp(UUIDv7.randomUUID());
        long after = System.currentTimeMillis();
        assertTrue(timestamp >= before && timestamp <= after + 1);
    }

}
