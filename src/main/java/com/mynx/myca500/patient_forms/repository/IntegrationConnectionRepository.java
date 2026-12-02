package com.mynx.myca500.patient_forms.repository;

import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.enums.IntegrationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface IntegrationConnectionRepository extends JpaRepository<IntegrationConnection, UUID> {

    Optional<IntegrationConnection> findFirstByWorkspaceIdAndStatusNot(UUID workspaceId, IntegrationStatus status);

    Optional<IntegrationConnection> findByIdAndWorkspaceId(UUID id, UUID workspaceId);


    @Modifying
    @Query("update IntegrationConnection c set c.status = :connected, "
            + "c.connectedAt = coalesce(c.connectedAt, :now), c.lastCheckedAt = :now "
            + "where c.id = :id and c.status in :loggedIn")
    int markConnected(@Param("id") UUID id, @Param("now") Instant now,
                      @Param("connected") IntegrationStatus connected,
                      @Param("loggedIn") Collection<IntegrationStatus> loggedIn);

    @Modifying
    @Query("update IntegrationConnection c set c.needsAttention = true, c.lastCheckedAt = :now "
            + "where c.id = :id and c.status <> :disconnected")
    int markNeedsAttention(@Param("id") UUID id, @Param("now") Instant now,
                           @Param("disconnected") IntegrationStatus disconnected);
}
