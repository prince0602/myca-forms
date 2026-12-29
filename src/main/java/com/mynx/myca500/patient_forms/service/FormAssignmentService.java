package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.EmailDto;
import com.mynx.myca500.patient_forms.dto.FormLinkResponse;
import com.mynx.myca500.patient_forms.entity.FormTemplate;
import com.mynx.myca500.patient_forms.entity.FormTemplateVersion;
import com.mynx.myca500.patient_forms.entity.Recipient;
import com.mynx.myca500.patient_forms.entity.SentForm;
import com.mynx.myca500.patient_forms.enums.AuditAction;
import com.mynx.myca500.patient_forms.enums.SentFormStatus;
import com.mynx.myca500.patient_forms.enums.TemplateStatus;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.exception.ResourceNotFoundException;
import com.mynx.myca500.patient_forms.exception.ValidationException;
import com.mynx.myca500.patient_forms.repository.FormTemplateRepository;
import com.mynx.myca500.patient_forms.repository.FormTemplateVersionRepository;
import com.mynx.myca500.patient_forms.repository.RecipientRepository;
import com.mynx.myca500.patient_forms.repository.SentFormRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FormAssignmentService {

    private static final String EMAIL_TEMPLATE = "form-request";

    private final FormTemplateRepository templates;
    private final FormTemplateVersionRepository versions;
    private final SentFormRepository sentForms;
    private final FormLinkService formLinkService;
    private final EmailService emailService;
    private final RecipientRepository recipients;
    private final FormUsageService formUsageService;
    private final AuditService auditService;

    @Value("${app.environment-url}")
    private String environmentUrl;


    @Value("${forms.link.default-expiration-hours:72}")
    private int defaultExpirationHours;

    @Value("${forms.link.resend-limit-per-hour:3}")
    private int resendLimitPerHour;

    @Value("${forms.template.max-expiration-hours:8760}")
    private int maxExpirationHours;

    @Transactional
    public FormLinkResponse createLink(UUID workspaceId, UUID templateId, String recipientId, String email,
                                       Integer expiresInHours, String createdBy) {
        return doCreateLink(workspaceId, templateId, recipientId, email, expiresInHours, createdBy, false);
    }

    @Transactional
    public FormLinkResponse createLinkForWorkspace(UUID workspaceId, UUID templateId, String recipientId,
                                                   String email, Integer expiresInHours, String createdBy) {
        return doCreateLink(workspaceId, templateId, recipientId, email, expiresInHours, createdBy, true);
    }

    private FormLinkResponse doCreateLink(UUID workspaceId, UUID templateId, String recipientId, String email,
                                          Integer expiresInHours, String createdBy, boolean consumeUsage) {
        FormTemplate template = templates.findByIdAndWorkspaceId(templateId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Template not found: " + templateId));
        if (template.getStatus() != TemplateStatus.ACTIVE) {
            throw new ValidationException("Template is not active: " + templateId);
        }
        if (consumeUsage) {
            formUsageService.consumeOne(workspaceId);
        }

        int pinnedVersion = template.getCurrentVersion();
        FormTemplateVersion version = requireVersion(templateId, pinnedVersion);

        Instant now = Instant.now();
        Instant expiresAt = now.plus(resolveExpirationHours(expiresInHours, version), ChronoUnit.HOURS);
        boolean sendEmail = email != null && !email.isBlank();

        SentForm sf = new SentForm();
        sf.setTemplateId(templateId);
        sf.setTemplateVersion(pinnedVersion);
        sf.setRecipientId(recipientId);
        sf.setRecipientEmail(sendEmail ? email : null);
        sf.setStatus(SentFormStatus.SENT);
        sf.setSentAt(now);
        sf.setExpiresAt(expiresAt);
        sf.setCreatedBy(createdBy);
        sentForms.save(sf);

        String token = formLinkService.create(sf.getId(), expiresAt);
        String link = fillUrl(token);

        String messageId = null;
        if (sendEmail) {
            messageId = emailLink(email, link);
        }

        return new FormLinkResponse(sf.getId().toString(), templateId.toString(), pinnedVersion,
                token, link, expiresAt, messageId);
    }



    @Transactional
    public FormLinkResponse resend(UUID workspaceId, UUID templateId, UUID sentFormId, Integer expiresInHours,
                                   UUID actorId) {
        SentForm sf = sentForms.findForUpdate(sentFormId, templateId)
                .orElseThrow(() -> new ResourceNotFoundException("Sent form not found: " + sentFormId));
        if (sf.getSubmittedAt() != null) {
            throw new BusinessException(ErrorCode.FORM_ALREADY_SUBMITTED);
        }
        if (sf.getRevokedAt() != null) {
            throw new BusinessException(ErrorCode.FORM_REVOKED);
        }
        String email = sf.getRecipientEmail();
        if (email == null || email.isBlank()) {
            throw new BusinessException(ErrorCode.RECIPIENT_EMAIL_REQUIRED);
        }

        FormTemplateVersion version = requireVersion(templateId, sf.getTemplateVersion());
        int hours = resolveExpirationHours(expiresInHours, version);
        Instant now = Instant.now();
        if (formLinkService.countResendsSince(sentFormId, now.minus(1, ChronoUnit.HOURS)) >= resendLimitPerHour) {
            throw new BusinessException(ErrorCode.FORM_RESEND_LIMIT);
        }

        Instant previousExpiresAt = sf.getExpiresAt();
        Instant expiresAt = now.plus(hours, ChronoUnit.HOURS);
        sf.setExpiresAt(expiresAt);
        sentForms.save(sf);

        String token = formLinkService.replace(sentFormId, expiresAt, now);
        String link = fillUrl(token);
        auditService.record(AuditAction.FORM_LINK_REGENERATED, actorId, workspaceId, sentFormId.toString(),
                Map.of("previousExpiresAt", String.valueOf(previousExpiresAt), "expiresAt", expiresAt.toString()));
        String messageId = emailLink(email, link);

        return new FormLinkResponse(sentFormId.toString(), templateId.toString(), sf.getTemplateVersion(),
                token, link, expiresAt, messageId);
    }

    private FormTemplateVersion requireVersion(UUID templateId, int versionNumber) {
        return versions.findByTemplateIdAndVersionNumber(templateId, versionNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Template " + templateId + " has no version " + versionNumber));
    }

    private String fillUrl(String token) {
        return environmentUrl + "/forms/fill?token=" + token;
    }

    private String emailLink(String email, String link) {
        return emailService.send(EmailDto.fromTemplate(email, EMAIL_TEMPLATE, Map.of("link", link))).messageId();
    }

    public String resolveRecipientEmail(UUID workspaceId, String recipientId, String email) {
        if (email != null && !email.isBlank()) {
            return email;
        }
        return RecipientService.parseId(recipientId)
                .flatMap(id -> recipients.findByIdAndWorkspaceId(id, workspaceId))
                .map(Recipient::getEmail)
                .orElseThrow(() -> new ResourceNotFoundException("Recipient not found: " + recipientId));
    }


    private int resolveExpirationHours(Integer requested, FormTemplateVersion version) {
        int hours;
        if (requested != null) {
            hours = requested;
        } else if (version.getExpirationHours() != null) {
            hours = version.getExpirationHours();
        } else {
            hours = defaultExpirationHours;
        }
        if (hours < 1 || hours > maxExpirationHours) {
            throw new ValidationException(
                    "Expiration must be a whole number of hours between 1 and " + maxExpirationHours);
        }
        return hours;
    }
}
