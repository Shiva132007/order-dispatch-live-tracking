package com.tomato.order_dispatch_live_tracking.actor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "actors")
public class Actor {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ActorRole role;

    @Column(name = "display_name", length = 120)
    private String displayName;

    @Column(length = 320)
    private String email;

    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    private Integer capacity;

    @Column(precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "last_location_at")
    private Instant lastLocationAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Actor() {
    }

    public Actor(
        ActorRole role,
        Integer capacity,
        BigDecimal latitude,
        BigDecimal longitude
    ) {
        this.role = role;
        this.capacity = capacity;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public Actor(
        ActorRole role,
        Integer capacity,
        BigDecimal latitude,
        BigDecimal longitude,
        String displayName,
        String email,
        String passwordHash
    ) {
        this(role, capacity, latitude, longitude);
        this.displayName = displayName;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (lastLocationAt == null && latitude != null && longitude != null) {
            lastLocationAt = createdAt;
        }
    }

    public UUID getId() {
        return id;
    }

    public ActorRole getRole() {
        return role;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public BigDecimal getLatitude() {
        return latitude;
    }

    public BigDecimal getLongitude() {
        return longitude;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getLastLocationAt() {
        return lastLocationAt;
    }

    public void updateLocation(BigDecimal latitude, BigDecimal longitude, Instant updatedAt) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.lastLocationAt = updatedAt;
    }
}
