package de.remsfal.common.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class MetaDataEntityTest {

    private static final class TestEntity extends MetaDataEntity {
    }

    @Test
    void created_SUCCESS_setsCreatedAndModifiedAt() {
        final TestEntity entity = new TestEntity();
        assertNull(entity.getCreatedAt());
        assertNull(entity.getModifiedAt());

        entity.created();
        assertNotNull(entity.getCreatedAt());
        assertEquals(entity.getCreatedAt(), entity.getModifiedAt());
    }

    @Test
    void equals_SUCCESS_comparesTimestamps() {
        final TestEntity entity = new TestEntity();
        final TestEntity other = new TestEntity();

        assertEquals(entity, entity);
        assertEquals(entity, other);
        // the entity must be the receiver of equals(), so the compared values are passed as actual values
        final Object noValue = null;
        final Object noEntity = "no entity";
        assertNotEquals(entity, noValue);
        assertNotEquals(entity, noEntity);

        // different timestamps
        entity.created();
        assertNotEquals(entity, other);
    }

}
