package com.mynx.myca500.patient_forms.repository;

import com.mynx.myca500.patient_forms.entity.Recipient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface RecipientRepository extends JpaRepository<Recipient, UUID> {

    Optional<Recipient> findByIdAndWorkspaceId(UUID id, UUID workspaceId);


    @Query("select r from Recipient r where r.workspaceId = :workspaceId "
            + "and (r.origin = com.mynx.myca500.patient_forms.enums.RecipientOrigin.MANUAL or r.lastSentAt is not null) "
            + "and lower(r.firstName) like lower(concat('%', :firstName, '%')) "
            + "and lower(r.lastName) like lower(concat('%', :lastName, '%')) "
            + "and lower(coalesce(r.email, '')) like lower(concat('%', :email, '%'))")
    Page<Recipient> findListed(@Param("workspaceId") UUID workspaceId, @Param("firstName") String firstName,
                               @Param("lastName") String lastName, @Param("email") String email, Pageable pageable);


    @Query("select r from Recipient r where r.workspaceId = :workspaceId "
            + "and (:firstName = '' or lower(r.firstName) = lower(:firstName)) "
            + "and (:lastName = '' or lower(r.lastName) = lower(:lastName)) "
            + "and (:email = '' or lower(coalesce(r.email, '')) like concat('%', :email, '%')) "
            + "and (cast(:dob as LocalDate) is null or r.dob = :dob) "
            + "order by r.lastSentAt desc nulls last, r.createdAt desc")
    List<Recipient> searchSaved(@Param("workspaceId") UUID workspaceId, @Param("firstName") String firstName,
                                @Param("lastName") String lastName, @Param("email") String email,
                                @Param("dob") LocalDate dob, Pageable pageable);

    @Transactional
    @Modifying
    @Query("update Recipient r set r.lastSentAt = :sentAt where r.id = :id")
    void markSent(@Param("id") UUID id, @Param("sentAt") Instant sentAt);

    @Query("select r from Recipient r where r.workspaceId = :workspaceId and r.email = :email "
            + "and lower(r.firstName) = lower(:firstName) and lower(r.lastName) = lower(:lastName)")
    Optional<Recipient> findIdentity(@Param("workspaceId") UUID workspaceId,
                                     @Param("email") String email,
                                     @Param("firstName") String firstName,
                                     @Param("lastName") String lastName);

    /**
     * Identity of a recipient without email: first name + last name (case-insensitive) + DOB.
     * Not backed by a unique index, so the most recently used match wins if duplicates already exist.
     */
    @Query("select r from Recipient r where r.workspaceId = :workspaceId and r.email is null "
            + "and lower(r.firstName) = lower(:firstName) and lower(r.lastName) = lower(:lastName) "
            + "and r.dob = :dob "
            + "order by r.lastSentAt desc nulls last, r.createdAt desc")
    List<Recipient> findNoEmailIdentity(@Param("workspaceId") UUID workspaceId,
                                        @Param("firstName") String firstName,
                                        @Param("lastName") String lastName,
                                        @Param("dob") LocalDate dob,
                                        Pageable pageable);

    default Optional<Recipient> findNoEmailIdentity(UUID workspaceId, String firstName, String lastName,
                                                    LocalDate dob) {
        return findNoEmailIdentity(workspaceId, firstName, lastName, dob, Pageable.ofSize(1))
                .stream().findFirst();
    }
}
