package com.mynx.myca500.patient_forms.repository;

import com.mynx.myca500.patient_forms.entity.RecipientSourceLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface RecipientSourceLinkRepository extends JpaRepository<RecipientSourceLink, UUID> {

    List<RecipientSourceLink> findByConnectionIdAndExternalIdIn(UUID connectionId, Collection<String> externalIds);

    List<RecipientSourceLink> findByRecipientIdInAndActiveTrue(Collection<UUID> recipientIds);

    @Modifying
    @Query("update RecipientSourceLink l set l.active = false, l.deactivatedAt = :now "
            + "where l.connectionId = :connectionId and l.active = true")
    int deactivateAll(@Param("connectionId") UUID connectionId, @Param("now") Instant now);
}
