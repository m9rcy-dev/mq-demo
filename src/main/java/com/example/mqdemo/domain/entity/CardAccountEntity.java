package com.example.mqdemo.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "card_accounts")
public class CardAccountEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "account_id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "account_number", nullable = false, unique = true, length = 50)
    private String accountNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "facility_id", nullable = false)
    private BusinessFacilityEntity facility;

    @Column(name = "account_type", nullable = false, length = 30)
    private String accountType;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "opened_at", nullable = false)
    private LocalDate openedAt;

    @Column(name = "created_at", nullable = false)
    @CreationTimestamp
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    @UpdateTimestamp
    private OffsetDateTime updatedAt;

    protected CardAccountEntity() {
    }

    public CardAccountEntity(String accountNumber, BusinessFacilityEntity facility) {
        this.accountNumber = accountNumber;
        this.facility = facility;
        this.accountType = "STANDARD";
        this.status = "ACTIVE";
        this.openedAt = LocalDate.now();
    }

    @PrePersist
    void onCreate() {
        if (accountType == null) {
            accountType = "STANDARD";
        }
        if (status == null) {
            status = "ACTIVE";
        }
        if (openedAt == null) {
            openedAt = LocalDate.now();
        }
    }

    public void updateFrom(BusinessFacilityEntity facility) {
        this.facility = facility;
        this.accountType = "STANDARD";
        this.status = "ACTIVE";
    }

    public UUID getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public BusinessFacilityEntity getFacility() {
        return facility;
    }

    public String getAccountType() {
        return accountType;
    }

    public String getStatus() {
        return status;
    }

    public LocalDate getOpenedAt() {
        return openedAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
