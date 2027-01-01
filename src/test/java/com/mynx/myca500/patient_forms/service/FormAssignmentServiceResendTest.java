package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.EmailDto;
import com.mynx.myca500.patient_forms.dto.EmailSentResponse;
import com.mynx.myca500.patient_forms.dto.FormLinkResponse;
import com.mynx.myca500.patient_forms.entity.FormTemplateVersion;
import com.mynx.myca500.patient_forms.entity.SentForm;
import com.mynx.myca500.patient_forms.enums.AuditAction;
import com.mynx.myca500.patient_forms.enums.SentFormStatus;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.exception.ResourceCreationException;
import com.mynx.myca500.patient_forms.exception.ResourceNotFoundException;
import com.mynx.myca500.patient_forms.exception.ValidationException;
import com.mynx.myca500.patient_forms.repository.FormTemplateRepository;
import com.mynx.myca500.patient_forms.repository.FormTemplateVersionRepository;
import com.mynx.myca500.patient_forms.repository.RecipientRepository;
import com.mynx.myca500.patient_forms.repository.SentFormRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FormAssignmentServiceResendTest {

    FormTemplateRepository templates = mock(FormTemplateRepository.class);
    FormTemplateVersionRepository versions = mock(FormTemplateVersionRepository.class);
    SentFormRepository sentForms = mock(SentFormRepository.class);
    FormLinkService links = mock(FormLinkService.class);
    EmailService emails = mock(EmailService.class);
    FormUsageService usage = mock(FormUsageService.class);
    AuditService audit = mock(AuditService.class);
    FormAssignmentService service = new FormAssignmentService(templates, versions, sentForms, links, emails,
            mock(RecipientRepository.class), usage, audit);

    UUID ws = UUID.randomUUID();
    UUID templateId = UUID.randomUUID();
    UUID sentFormId = UUID.randomUUID();
    UUID actor = UUID.randomUUID();
    Instant sentAt = Instant.now().minus(10, ChronoUnit.DAYS);
    SentForm form = new SentForm();
    FormTemplateVersion version = new FormTemplateVersion();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "defaultExpirationHours", 72);
        ReflectionTestUtils.setField(service, "maxExpirationHours", 8760);
        ReflectionTestUtils.setField(service, "resendLimitPerHour", 3);

        form.setId(sentFormId);
        form.setTemplateId(templateId);
        form.setTemplateVersion(2);
        form.setStatus(SentFormStatus.IN_PROGRESS);
        form.setSentAt(sentAt);
        form.setExpiresAt(sentAt.plus(3, ChronoUnit.DAYS));
        form.setRecipientEmail("patient@example.com");
        version.setExpirationHours(48);

        when(sentForms.findForUpdate(sentFormId, templateId)).thenReturn(Optional.of(form));
        when(versions.findByTemplateIdAndVersionNumber(templateId, 2)).thenReturn(Optional.of(version));
        when(links.replace(eq(sentFormId), any(), any())).thenReturn("new-token");
        when(links.fillUrl("new-token")).thenReturn("https://app.test/forms/fill?token=new-token");
        when(emails.send(any())).thenReturn(new EmailSentResponse("msg-1"));
    }

    @Test
    void resendsExpiredFormKeepingItsVersionStatusAndSentDate() {
        FormLinkResponse r = resend(null);

        assertThat(r.sentFormId()).isEqualTo(sentFormId.toString());
        assertThat(r.templateVersion()).isEqualTo(2);
        assertThat(r.link()).isEqualTo("https://app.test/forms/fill?token=new-token");
        assertThat(r.emailMessageId()).isEqualTo("msg-1");
        assertThat(r.expiresAt()).isCloseTo(Instant.now().plus(Duration.ofHours(48)), within(1, ChronoUnit.MINUTES));
        assertThat(form.getExpiresAt()).isEqualTo(r.expiresAt());
        assertThat(form.getStatus()).isEqualTo(SentFormStatus.IN_PROGRESS);
        assertThat(form.getSentAt()).isEqualTo(sentAt);
        verify(links).replace(eq(sentFormId), eq(r.expiresAt()), any());

        ArgumentCaptor<EmailDto> email = ArgumentCaptor.forClass(EmailDto.class);
        verify(emails).send(email.capture());
        assertThat(email.getValue().to()).isEqualTo("patient@example.com");
        assertThat(email.getValue().values()).containsEntry("link", r.link());
    }

    @Test
    void consumesNoUsageAndDoesNotNeedAnActiveTemplate() {
        resend(null);

        verifyNoInteractions(usage, templates);
    }

    @Test
    void auditsWithoutTheToken() {
        resend(null);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.forClass(Map.class);
        verify(audit).record(eq(AuditAction.FORM_LINK_REGENERATED), eq(actor), eq(ws), eq(sentFormId.toString()),
                details.capture());
        assertThat(details.getValue().toString()).doesNotContain("new-token");
    }

    @Test
    void usesRequestedExpiryAndRejectsOneOverTheMaximum() {
        assertThat(resend(5).expiresAt())
                .isCloseTo(Instant.now().plus(Duration.ofHours(5)), within(1, ChronoUnit.MINUTES));
        assertThatThrownBy(() -> resend(8761)).isInstanceOf(ValidationException.class);
    }

    @Test
    void rejectsFormOutsideTheTemplate() {
        assertThatThrownBy(() -> service.resend(ws, UUID.randomUUID(), sentFormId, null, actor))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(links, emails, audit);
    }

    @Test
    void rejectsSubmittedForm() {
        form.setSubmittedAt(Instant.now());
        assertRejected(ErrorCode.FORM_ALREADY_SUBMITTED);
    }

    @Test
    void rejectsRevokedForm() {
        form.setRevokedAt(Instant.now());
        assertRejected(ErrorCode.FORM_REVOKED);
    }

    @Test
    void rejectsFormWithoutEmail() {
        form.setRecipientEmail(null);
        assertRejected(ErrorCode.RECIPIENT_EMAIL_REQUIRED);
    }

    @Test
    void allowsThirdResendInAnHourButNotTheFourth() {
        when(links.countResendsSince(eq(sentFormId), any())).thenReturn(2L);
        resend(null);

        clearInvocations(links, emails);
        when(links.countResendsSince(eq(sentFormId), any())).thenReturn(3L);
        assertRejected(ErrorCode.FORM_RESEND_LIMIT);
    }

    @Test
    void emailFailureRollsBackTheTransaction() {
        when(emails.send(any())).thenThrow(new ResourceCreationException("Failed to send email"));
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ProxyFactory factory = new ProxyFactory(service);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor((TransactionManager) txManager,
                new AnnotationTransactionAttributeSource()));
        FormAssignmentService proxied = (FormAssignmentService) factory.getProxy();

        assertThatThrownBy(() -> proxied.resend(ws, templateId, sentFormId, null, actor))
                .isInstanceOf(ResourceCreationException.class);
        verify(txManager).rollback(any());
        verify(txManager, never()).commit(any());
    }

    private FormLinkResponse resend(Integer hours) {
        return service.resend(ws, templateId, sentFormId, hours, actor);
    }

    private void assertRejected(ErrorCode code) {
        assertThatThrownBy(() -> resend(null)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
        verify(links, never()).replace(any(), any(), any());
        verify(emails, never()).send(any());
    }
}
