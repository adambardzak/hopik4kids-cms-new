package cz.hopik4kids.cms.familyapp.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * One RevenueCat webhook as received (docs/family-app.md §10). Append-only log, never updated, so no
 * {@code BaseEntity} timestamps: {@code receivedAt} is the only time that matters.
 */
@Entity
@Table(name = "app_subscription_event")
public class SubscriptionEvent {

    @Id
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    /** RevenueCat {@code event.id}; unique, makes retried deliveries a no-op. */
    @Column(name = "event_id", nullable = false, unique = true, updatable = false)
    private String eventId;

    /** {@code null} when no family matched (or the family was deleted since). */
    @Column(name = "family_id")
    private String familyId;

    @Column(nullable = false, length = 64)
    private String type;

    @Column(name = "product_id")
    private String productId;

    @Column(length = 64)
    private String store;

    @Column(length = 32)
    private String environment;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String payload;

    @PrePersist
    void assignId() {
        if (id == null) {
            id = UUID.randomUUID().toString();
        }
    }

    public String getId() {
        return id;
    }

    public String getEventId() {
        return eventId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getProductId() {
        return productId;
    }

    public void setProductId(String productId) {
        this.productId = productId;
    }

    public String getStore() {
        return store;
    }

    public void setStore(String store) {
        this.store = store;
    }

    public String getEnvironment() {
        return environment;
    }

    public void setEnvironment(String environment) {
        this.environment = environment;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }
}
