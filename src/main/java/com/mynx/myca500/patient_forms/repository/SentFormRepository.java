package com.mynx.myca500.patient_forms.repository;


import com.mynx.myca500.patient_forms.entity.SentForm;
import com.mynx.myca500.patient_forms.enums.SentFormStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SentFormRepository extends JpaRepository<SentForm, UUID> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SentForm s set s.status = :to, s.openedAt = :now "
            + "where s.id = :id and s.status = :from")
    int transition(@Param("id") UUID id,
                   @Param("from") SentFormStatus from,
                   @Param("to") SentFormStatus to,
                   @Param("now") Instant now);

    default int markOpened(UUID id, Instant now) {
        return transition(id, SentFormStatus.SENT, SentFormStatus.OPENED, now);
    }

    interface TemplateSentCount {
        UUID getTemplateId();
        long getTotal();
    }

       @Modifying(clearAutomatically = true, flushAutomatically = true)
   @Query("update SentForm s set s.status = :status, s.submittedAt = :now "
                      + "where s.id = :id and s.submittedAt is null and s.revokedAt is null "
                       + "and (s.expiresAt is null or s.expiresAt > :now)")
   int submitIfOpen(@Param("id") UUID id,
                   @Param("status") SentFormStatus status,
                    @Param("now") Instant now);

            default int markSubmitted(UUID id, Instant now) {
              return submitIfOpen(id, SentFormStatus.SUBMITTED, now);
            }

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SentForm s set s.status = :status, "
            + "s.openedAt = coalesce(s.openedAt, :now) "
            + "where s.id = :id and s.submittedAt is null and s.revokedAt is null "
            + "and (s.expiresAt is null or s.expiresAt > :now)")
    int draftIfOpen(@Param("id") UUID id,
                    @Param("status") SentFormStatus status,
                    @Param("now") Instant now);

    default int markInProgress(UUID id, Instant now) {
        return draftIfOpen(id, SentFormStatus.IN_PROGRESS, now);
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SentForm s where s.id = :id and s.templateId = :templateId")
    Optional<SentForm> lockByIdAndTemplateId(@Param("id") UUID id, @Param("templateId") UUID templateId);

    Optional<SentForm> findByIdAndTemplateId(UUID id, UUID templateId);

    Page<SentForm> findByTemplateId(UUID templateId, Pageable pageable);

    Page<SentForm> findByTemplateIdAndRecipientId(UUID templateId, String recipientId, Pageable pageable);

    @Query("select s.templateId as templateId, count(s) as total from SentForm s "
            + "where s.templateId in :ids group by s.templateId")
    List<TemplateSentCount> countByTemplateIds(@Param("ids") Collection<UUID> ids);

    interface DailySentCount {
        String getDay();
        long getTotal();
    }

    @Query(value = "select to_char(s.sent_at at time zone :tz, 'YYYY-MM-DD') as day, count(*) as total "
            + "from sent_forms s join form_templates t on t.id = s.template_id "
            + "where t.workspace_id = :workspaceId and s.sent_at >= :from and s.sent_at < :to "
            + "group by day order by day", nativeQuery = true)
    List<DailySentCount> countDailyByWorkspace(@Param("workspaceId") UUID workspaceId,
                                               @Param("from") Instant from,
                                               @Param("to") Instant to,
                                               @Param("tz") String timezone);

    @Query(value = "select to_char(s.sent_at at time zone :tz, 'YYYY-MM-DD') as day, count(*) as total "
            + "from sent_forms s "
            + "where s.template_id = :templateId and s.sent_at >= :from and s.sent_at < :to "
            + "group by day order by day", nativeQuery = true)
    List<DailySentCount> countDailyByTemplate(@Param("templateId") UUID templateId,
                                              @Param("from") Instant from,
                                              @Param("to") Instant to,
                                              @Param("tz") String timezone);
}
