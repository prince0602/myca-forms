package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.EmailDto;
import com.mynx.myca500.patient_forms.dto.EmailSentResponse;
import com.mynx.myca500.patient_forms.dto.FormLinkResponse;
import com.mynx.myca500.patient_forms.dto.response.FormLinkViewResponse;
import com.mynx.myca500.patient_forms.entity.FormTemplate;
import com.mynx.myca500.patient_forms.entity.FormTemplateVersion;
import com.mynx.myca500.patient_forms.entity.Recipient;
import com.mynx.myca500.patient_forms.entity.SentForm;
import com.mynx.myca500.patient_forms.enums.AuditAction;
import com.mynx.myca500.patient_forms.enums.LinkState;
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
import java.util.Optional;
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
        FormTemplateVersion version = versions.findByTemplateIdAndVersionNumber(templateId, pinnedVersion)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Template " + templateId + " has no version " + pinnedVersion));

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
        String link = linkUrl(token);

        String messageId = sendEmail ? emailLink(email, link) : null;

        return new FormLinkResponse(sf.getId().toString(), templateId.toString(), pinnedVersion,
                token, link, expiresAt, messageId);
    }


    @Transactional
    public FormLinkViewResponse viewLink(UUID workspaceId, UUID templateId, UUID sentFormId, UUID actorUserId) {
        SentForm sf = sentForms.findByIdAndTemplateId(sentFormId, templateId)
                .orElseThrow(() -> new ResourceNotFoundException("Sent form not found: " + sentFormId));
        LinkState state = stateOf(sf, Instant.now());
        String link = state == LinkState.ACTIVE
                ? formLinkService.recover(sentFormId).map(this::linkUrl).orElse(null)
                : null;
        auditService.record(AuditAction.FORM_LINK_VIEWED, actorUserId, workspaceId, sentFormId.toString(),
                Map.of("state", state.name()));
        return toView(sf, state, link);
    }

    @Transactional
    public FormLinkViewResponse regenerateLink(UUID workspaceId, UUID templateId, UUID sentFormId,
                                               Integer expiresInHours, boolean sendEmail, UUID actorUserId) {
        SentForm sf = sentForms.lockByIdAndTemplateId(sentFormId, templateId)
                .orElseThrow(() -> new ResourceNotFoundException("Sent form not found: " + sentFormId));
        Instant now = Instant.now();
        LinkState state = stateOf(sf, now);
        if (state == LinkState.SUBMITTED) {
            throw new BusinessException(ErrorCode.FORM_ALREADY_SUBMITTED);
        }
        if (state == LinkState.REVOKED) {
            throw new BusinessException(ErrorCode.FORM_REVOKED);
        }
        if (sendEmail && (sf.getRecipientEmail() == null || sf.getRecipientEmail().isBlank())) {
            sf.setRecipientEmail(savedEmail(workspaceId, sf.getRecipientId()));
        }
        FormTemplateVersion version = versions.findByTemplateIdAndVersionNumber(templateId, sf.getTemplateVersion())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Template " + templateId + " has no version " + sf.getTemplateVersion()));
        Instant expiresAt = now.plus(resolveExpirationHours(expiresInHours, version), ChronoUnit.HOURS);

        formLinkService.revokeAll(sentFormId, now);
        String link = linkUrl(formLinkService.create(sentFormId, expiresAt));
        sf.setExpiresAt(expiresAt);
        sentForms.save(sf);
        auditService.record(AuditAction.FORM_LINK_REGENERATED, actorUserId, workspaceId, sentFormId.toString(),
                Map.of("emailed", sendEmail));
        if (sendEmail) {
            emailLink(sf.getRecipientEmail(), link);
        }
        return toView(sf, LinkState.ACTIVE, link);
    }

    public String resolveRecipientEmail(UUID workspaceId, String recipientId, String email) {
        if (email != null && !email.isBlank()) {
            return email;
        }
        return findRecipient(workspaceId, recipientId)
                .orElseThrow(() -> new ResourceNotFoundException("Recipient not found: " + recipientId))
                .getEmail();
    }

    private Optional<Recipient> findRecipient(UUID workspaceId, String recipientId) {
        return RecipientService.parseId(recipientId)
                .flatMap(id -> recipients.findByIdAndWorkspaceId(id, workspaceId));
    }

    private String savedEmail(UUID workspaceId, String recipientId) {
        return findRecipient(workspaceId, recipientId)
                .map(Recipient::getEmail)
                .filter(email -> !email.isBlank())
                .orElseThrow(() -> new BusinessException(ErrorCode.RECIPIENT_EMAIL_MISSING));
    }

    private String linkUrl(String token) {
        return environmentUrl + "/forms/fill?token=" + token;
    }

    private String emailLink(String email, String link) {
        EmailSentResponse sent = emailService.send(
                EmailDto.fromTemplate(email, EMAIL_TEMPLATE, Map.of("link", link)));
        return sent.messageId();
    }

    private static LinkState stateOf(SentForm sf, Instant now) {
        if (sf.getSubmittedAt() != null) return LinkState.SUBMITTED;
        if (sf.getRevokedAt() != null) return LinkState.REVOKED;
        if (sf.getExpiresAt() != null && !now.isBefore(sf.getExpiresAt())) return LinkState.EXPIRED;
        return LinkState.ACTIVE;
    }

    private static FormLinkViewResponse toView(SentForm sf, LinkState state, String link) {
        return new FormLinkViewResponse(state, link, sf.getExpiresAt(), sf.getRecipientEmail(),
                state == LinkState.ACTIVE || state == LinkState.EXPIRED);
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
