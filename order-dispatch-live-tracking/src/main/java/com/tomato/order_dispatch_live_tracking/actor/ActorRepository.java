package com.tomato.order_dispatch_live_tracking.actor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ActorRepository extends JpaRepository<Actor, UUID> {
    boolean existsByIdAndRole(UUID id, ActorRole role);

    Optional<Actor> findByIdAndRole(UUID id, ActorRole role);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        update Actor actor
        set actor.latitude = :latitude,
            actor.longitude = :longitude,
            actor.lastLocationAt = :updatedAt
        where actor.id = :id and actor.role = :role
        """)
    int updateLocation(
        @Param("id") UUID id,
        @Param("role") ActorRole role,
        @Param("latitude") java.math.BigDecimal latitude,
        @Param("longitude") java.math.BigDecimal longitude,
        @Param("updatedAt") Instant updatedAt
    );

    List<Actor> findByRoleAndLastLocationAtAfter(ActorRole role, Instant cutoff);

    Optional<Actor> findByEmail(String email);

    boolean existsByEmail(String email);

    List<Actor> findByRoleAndEmailIsNotNullOrderByDisplayNameAsc(ActorRole role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Actor a where a.id = :id")
    Optional<Actor> findByIdForUpdate(@Param("id") UUID id);
}
