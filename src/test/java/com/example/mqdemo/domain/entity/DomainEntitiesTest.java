package com.example.mqdemo.domain.entity;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class DomainEntitiesTest {

    @Test
    void businessFacilityEntityInitializesAndUpdatesState() {
        BusinessFacilityEntity entity = new BusinessFacilityEntity("bf-1", "Acme");

        entity.onCreate();
        entity.updateFrom("Acme Updated");

        assertThat(entity.getExternalFacilityId()).isEqualTo("bf-1");
        assertThat(entity.getBusinessName()).isEqualTo("Acme Updated");
        assertThat(entity.getStatus()).isEqualTo("ACTIVE");
        assertThat(entity.getId()).isNull();
    }

    @Test
    void businessFacilityEntityUsesHibernateTimestampAnnotations() throws Exception {
        assertThat(field("createdAt", BusinessFacilityEntity.class).getAnnotation(CreationTimestamp.class)).isNotNull();
        assertThat(field("updatedAt", BusinessFacilityEntity.class).getAnnotation(UpdateTimestamp.class)).isNotNull();

        BusinessFacilityEntity entity = new BusinessFacilityEntity("bf-9", "Audit");
        OffsetDateTime createdAt = OffsetDateTime.parse("2026-01-01T00:00:00Z");
        OffsetDateTime updatedAt = OffsetDateTime.parse("2026-01-02T00:00:00Z");
        ReflectionTestUtils.setField(entity, "createdAt", createdAt);
        ReflectionTestUtils.setField(entity, "updatedAt", updatedAt);

        assertThat(entity.getCreatedAt()).isEqualTo(createdAt);
        assertThat(entity.getUpdatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void businessFacilityEntityAppliesDefaultsFromJpaConstructorPath() {
        BusinessFacilityEntity entity = new BusinessFacilityEntity();

        ReflectionTestUtils.setField(entity, "externalFacilityId", "bf-2");
        ReflectionTestUtils.setField(entity, "businessName", "Globex");

        entity.onCreate();

        assertThat(entity.getStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void cardAccountEntityInitializesAndUpdatesState() {
        BusinessFacilityEntity facility = new BusinessFacilityEntity("bf-1", "Acme");
        facility.onCreate();
        CardAccountEntity entity = new CardAccountEntity("ACC-1", facility);

        entity.onCreate();
        entity.updateFrom(facility);

        assertThat(entity.getAccountNumber()).isEqualTo("ACC-1");
        assertThat(entity.getFacility()).isSameAs(facility);
        assertThat(entity.getAccountType()).isEqualTo("STANDARD");
        assertThat(entity.getStatus()).isEqualTo("ACTIVE");
        assertThat(entity.getOpenedAt()).isNotNull();
        assertThat(entity.getId()).isNull();
    }

    @Test
    void cardAccountEntityUsesHibernateTimestampAnnotations() throws Exception {
        assertThat(field("createdAt", CardAccountEntity.class).getAnnotation(CreationTimestamp.class)).isNotNull();
        assertThat(field("updatedAt", CardAccountEntity.class).getAnnotation(UpdateTimestamp.class)).isNotNull();

        CardAccountEntity entity = new CardAccountEntity();
        OffsetDateTime createdAt = OffsetDateTime.parse("2026-01-01T00:00:00Z");
        OffsetDateTime updatedAt = OffsetDateTime.parse("2026-01-02T00:00:00Z");
        ReflectionTestUtils.setField(entity, "createdAt", createdAt);
        ReflectionTestUtils.setField(entity, "updatedAt", updatedAt);

        assertThat(entity.getCreatedAt()).isEqualTo(createdAt);
        assertThat(entity.getUpdatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void cardAccountEntityAppliesDefaultsFromJpaConstructorPath() {
        BusinessFacilityEntity facility = new BusinessFacilityEntity("bf-2", "Globex");
        facility.onCreate();
        CardAccountEntity entity = new CardAccountEntity();

        ReflectionTestUtils.setField(entity, "accountNumber", "ACC-2");
        ReflectionTestUtils.setField(entity, "facility", facility);

        entity.onCreate();

        assertThat(entity.getAccountType()).isEqualTo("STANDARD");
        assertThat(entity.getStatus()).isEqualTo("ACTIVE");
        assertThat(entity.getOpenedAt()).isNotNull();
    }

    @Test
    void cardEntityInitializesAndUpdatesState() {
        BusinessFacilityEntity facility = new BusinessFacilityEntity("bf-1", "Acme");
        facility.onCreate();
        CardAccountEntity account = new CardAccountEntity("ACC-1", facility);
        account.onCreate();
        CardEntity entity = new CardEntity(
                "4111111111111111",
                "tok_1",
                account,
                "Primary",
                "Alice",
                LocalDate.parse("2029-01-01"),
                "ACTIVE",
                LocalDate.parse("2026-01-01"));

        entity.onCreate();
        entity.updateFrom(account, "tok_2", "Renamed", "Bob",
                LocalDate.parse("2030-01-01"), "BLOCKED", LocalDate.parse("2026-02-01"));

        assertThat(entity.getCardNumber()).isEqualTo("4111111111111111");
        assertThat(entity.getCardToken()).isEqualTo("tok_2");
        assertThat(entity.getAccount()).isSameAs(account);
        assertThat(entity.getCardName()).isEqualTo("Renamed");
        assertThat(entity.getCardholderName()).isEqualTo("Bob");
        assertThat(entity.getExpiryDate()).isEqualTo(LocalDate.parse("2030-01-01"));
        assertThat(entity.getStatus()).isEqualTo("BLOCKED");
        assertThat(entity.getIssueDate()).isEqualTo(LocalDate.parse("2026-02-01"));
        assertThat(entity.getId()).isNull();
    }

    @Test
    void cardEntityUsesHibernateTimestampAnnotations() throws Exception {
        assertThat(field("createdAt", CardEntity.class).getAnnotation(CreationTimestamp.class)).isNotNull();
        assertThat(field("updatedAt", CardEntity.class).getAnnotation(UpdateTimestamp.class)).isNotNull();

        CardEntity entity = new CardEntity();
        OffsetDateTime createdAt = OffsetDateTime.parse("2026-01-01T00:00:00Z");
        OffsetDateTime updatedAt = OffsetDateTime.parse("2026-01-02T00:00:00Z");
        ReflectionTestUtils.setField(entity, "createdAt", createdAt);
        ReflectionTestUtils.setField(entity, "updatedAt", updatedAt);

        assertThat(entity.getCreatedAt()).isEqualTo(createdAt);
        assertThat(entity.getUpdatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void cardEntityAppliesDefaultsFromJpaConstructorPath() {
        BusinessFacilityEntity facility = new BusinessFacilityEntity("bf-2", "Globex");
        facility.onCreate();
        CardAccountEntity account = new CardAccountEntity("ACC-2", facility);
        account.onCreate();
        CardEntity entity = new CardEntity();

        ReflectionTestUtils.setField(entity, "cardNumber", "4111111111112222");
        ReflectionTestUtils.setField(entity, "cardToken", "tok_2");
        ReflectionTestUtils.setField(entity, "account", account);
        ReflectionTestUtils.setField(entity, "expiryDate", LocalDate.parse("2030-01-01"));

        entity.onCreate();

        assertThat(entity.getCardName()).isEqualTo("Business Card");
        assertThat(entity.getStatus()).isEqualTo("ACTIVE");
        assertThat(entity.getIssueDate()).isNotNull();
    }

    private static Field field(String name, Class<?> type) throws NoSuchFieldException {
        return type.getDeclaredField(name);
    }
}
