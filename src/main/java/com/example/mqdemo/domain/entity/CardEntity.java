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
@Table(name = "cards")
public class CardEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "card_id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "card_number", nullable = false, unique = true, length = 50)
    private String cardNumber;

    @Column(name = "card_token", nullable = false, unique = true, length = 100)
    private String cardToken;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private CardAccountEntity account;

    @Column(name = "card_name", nullable = false, length = 100)
    private String cardName;

    @Column(name = "cardholder_name", length = 255)
    private String cardholderName;

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "created_at", nullable = false)
    @CreationTimestamp
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    @UpdateTimestamp
    private OffsetDateTime updatedAt;

    protected CardEntity() {
    }

    public CardEntity(String cardNumber,
                      String cardToken,
                      CardAccountEntity account,
                      String cardName,
                      String cardholderName,
                      LocalDate expiryDate,
                      String status,
                      LocalDate issueDate) {
        this.cardNumber = cardNumber;
        this.cardToken = cardToken;
        this.account = account;
        this.cardName = cardName;
        this.cardholderName = cardholderName;
        this.expiryDate = expiryDate;
        this.status = status;
        this.issueDate = issueDate;
    }

    @PrePersist
    void onCreate() {
        if (cardName == null) {
            cardName = "Business Card";
        }
        if (status == null) {
            status = "ACTIVE";
        }
        if (issueDate == null) {
            issueDate = LocalDate.now();
        }
    }

    public void updateFrom(CardAccountEntity account,
                           String cardToken,
                           String cardName,
                           String cardholderName,
                           LocalDate expiryDate,
                           String status,
                           LocalDate issueDate) {
        this.account = account;
        this.cardToken = cardToken;
        this.cardName = cardName;
        this.cardholderName = cardholderName;
        this.expiryDate = expiryDate;
        this.status = status;
        this.issueDate = issueDate;
    }

    public UUID getId() {
        return id;
    }

    public String getCardNumber() {
        return cardNumber;
    }

    public String getCardToken() {
        return cardToken;
    }

    public CardAccountEntity getAccount() {
        return account;
    }

    public String getCardName() {
        return cardName;
    }

    public String getCardholderName() {
        return cardholderName;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public String getStatus() {
        return status;
    }

    public LocalDate getIssueDate() {
        return issueDate;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
