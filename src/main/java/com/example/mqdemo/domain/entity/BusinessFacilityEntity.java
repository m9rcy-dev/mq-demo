package com.example.mqdemo.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "business_facilities")
public class BusinessFacilityEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "facility_id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "external_facility_id", nullable = false, unique = true, length = 100)
    private String externalFacilityId;

    @Column(name = "business_name", nullable = false, length = 255)
    private String businessName;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false)
    @CreationTimestamp
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    @UpdateTimestamp
    private OffsetDateTime updatedAt;

    protected BusinessFacilityEntity() {
    }

    public BusinessFacilityEntity(String externalFacilityId, String businessName) {
        this.externalFacilityId = externalFacilityId;
        this.businessName = businessName;
        this.status = "ACTIVE";
    }

    @PrePersist
    void onCreate() {
        if (status == null) {
            status = "ACTIVE";
        }
    }

    public void updateFrom(String businessName) {
        this.businessName = businessName;
        this.status = "ACTIVE";
    }

    public UUID getId() {
        return id;
    }

    public String getExternalFacilityId() {
        return externalFacilityId;
    }

    public String getBusinessName() {
        return businessName;
    }

    public String getStatus() {
        return status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
