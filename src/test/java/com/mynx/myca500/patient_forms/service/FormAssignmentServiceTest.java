package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.EmailDto;
import com.mynx.myca500.patient_forms.dto.EmailSentResponse;
import com.mynx.myca500.patient_forms.dto.FormLinkResponse;
import com.mynx.myca500.patient_forms.entity.FormTemplate;
import com.mynx.myca500.patient_forms.entity.FormTemplateVersion;
import com.mynx.myca500.patient_forms.entity.Recipient;
import com.mynx.myca500.patient_forms.entity.SentForm;
import com.mynx.myca500.patient_forms.enums.DeliveryMethod;
import com.mynx.myca500.patient_forms.enums.TemplateStatus;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.exception.ResourceNotFoundException;
import com.mynx.myca500.patient_forms.repository.FormTemplateRepository;
import com.mynx.myca500.patient_forms.repository.FormTemplateVersionRepository;
import com.mynx.myca500.patient_forms.repository.RecipientRepository;
import com.mynx.myca500.patient_forms.repository.SentFormRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FormAssignmentServiceTest {

    private static final UUID WS = UUID.randomUUID();
    private static final UUID TEMPLATE = UUID.randomUUID();
    private static final String RECIPIENT = UUID.randomUUID().toString();

    @Mock FormTemplateRepository templates;
    @Mock FormTemplateVersionRepository versions;
    @Mock SentFormRepository sentForms;
    @Mock FormLinkService formLinkService;
    @Mock EmailService emailService;
    @Mock RecipientRepository recipients;
    @Mock FormUsageService formUsageService;

    @InjectMocks FormAssignmentService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "environmentUrl", "https://app.test");
        ReflectionTestUtils.setField(service, "defaultExpirationHours", 72);
        ReflectionTestUtils.setField(service, "maxExpirationHours", 8760);

        FormTemplate template = new FormTemplate();
        template.setStatus(TemplateStatus.ACTIVE);
        template.setCurrentVersion(3);
        when(templates.findByIdAndWorkspaceId(TEMPLATE, WS)).thenReturn(Optional.of(template));
        when(versions.findByTemplateIdAndVersionNumber(TEMPLATE, 3))
                .thenReturn(Optional.of(new FormTemplateVersion()));
        when(sentForms.save(any(SentForm.class))).thenAnswer(inv -> {
            SentForm sf = inv.getArgument(0);
            sf.setId(UUID.randomUUID());
            return sf;
        });
        when(formLinkService.create(any(), any(Instant.class))).thenReturn("tok");
        when(emailService.send(any())).thenReturn(new EmailSentResponse("msg-1"));
    }

    @Test
    void emailAvailableAndNoMethod_defaultsToEmailAndSends() {
        FormLinkResponse r = service.createLinkForWorkspace(WS, TEMPLATE, RECIPIENT, "a@b.com", null, null, "sub");

        assertThat(r.deliveryMethod()).isEqualTo(DeliveryMethod.EMAIL);
        assertThat(r.emailMessageId()).isEqualTo("msg-1");
        assertThat(r.link()).isEqualTo("https://app.test/forms/fill?token=tok");
        ArgumentCaptor<EmailDto> email = ArgumentCaptor.forClass(EmailDto.class);
        verify(emailService).send(email.capture());
        assertThat(email.getValue().to()).isEqualTo("a@b.com");
        verify(formUsageService).consumeOne(WS);
        ArgumentCaptor<SentForm> sf = ArgumentCaptor.forClass(SentForm.class);
        verify(sentForms).save(sf.capture());
        assertThat(sf.getValue().getRecipientEmail()).isEqualTo("a@b.com");
    }

    @Test
    void legacyOverloadWithEmail_stillSendsEmail() {
        FormLinkResponse r = service.createLink(WS, TEMPLATE, RECIPIENT, "a@b.com", null, "sub");

        assertThat(r.deliveryMethod()).isEqualTo(DeliveryMethod.EMAIL);
        assertThat(r.emailMessageId()).isEqualTo("msg-1");
        verify(formUsageService, never()).consumeOne(any());
    }

    @Test
    void noEmailAndNoMethod_defaultsToLinkWithoutSending() {
        FormLinkResponse r = service.createLinkForWorkspace(WS, TEMPLATE, RECIPIENT, null, null, null, "sub");

        assertThat(r.deliveryMethod()).isEqualTo(DeliveryMethod.LINK);
        assertThat(r.emailMessageId()).isNull();
        assertThat(r.link()).isEqualTo("https://app.test/forms/fill?token=tok");
        verifyNoInteractions(emailService);
    }

    @Test
    void linkMethodWithEmail_doesNotSendEmail() {
        FormLinkResponse r = service.createLink(WS, TEMPLATE, RECIPIENT, "a@b.com", DeliveryMethod.LINK, null, "sub");

        assertThat(r.deliveryMethod()).isEqualTo(DeliveryMethod.LINK);
        assertThat(r.emailMessageId()).isNull();
        verifyNoInteractions(emailService);
        ArgumentCaptor<SentForm> sf = ArgumentCaptor.forClass(SentForm.class);
        verify(sentForms).save(sf.capture());
        assertThat(sf.getValue().getRecipientEmail()).isNull();
    }

    @Test
    void emailMethodWithoutEmail_rejectedBeforeAnySideEffect() {
        assertThatThrownBy(() -> service.createLinkForWorkspace(WS, TEMPLATE, RECIPIENT, "  ",
                DeliveryMethod.EMAIL, null, "sub"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.RECIPIENT_EMAIL_REQUIRED);

        verifyNoInteractions(formUsageService, sentForms, formLinkService, emailService);
    }

    @Test
    void recipientEmailRequired_is400() {
        assertThat(ErrorCode.RECIPIENT_EMAIL_REQUIRED.getStatus().value()).isEqualTo(400);
    }

    @Test
    void resolveRecipientEmail_prefersGivenEmail() {
        assertThat(service.resolveRecipientEmail(WS, RECIPIENT, "x@y.com")).isEqualTo("x@y.com");
        verifyNoInteractions(recipients);
    }

    @Test
    void resolveRecipientEmail_recipientWithoutEmailIsNotTreatedAsMissing() {
        when(recipients.findByIdAndWorkspaceId(UUID.fromString(RECIPIENT), WS))
                .thenReturn(Optional.of(new Recipient()));

        assertThat(service.resolveRecipientEmail(WS, RECIPIENT, null)).isNull();
    }

    @Test
    void resolveRecipientEmail_returnsSavedEmail() {
        Recipient r = new Recipient();
        r.setEmail("saved@b.com");
        when(recipients.findByIdAndWorkspaceId(UUID.fromString(RECIPIENT), WS)).thenReturn(Optional.of(r));

        assertThat(service.resolveRecipientEmail(WS, RECIPIENT, "")).isEqualTo("saved@b.com");
    }

    @Test
    void resolveRecipientEmail_unknownRecipientIsNotFound() {
        when(recipients.findByIdAndWorkspaceId(any(), eq(WS))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resolveRecipientEmail(WS, RECIPIENT, null))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.resolveRecipientEmail(WS, "not-a-uuid", null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void resolveDeliveryMethod_rules() {
        assertThat(FormAssignmentService.resolveDeliveryMethod(null, "a@b.com")).isEqualTo(DeliveryMethod.EMAIL);
        assertThat(FormAssignmentService.resolveDeliveryMethod(null, null)).isEqualTo(DeliveryMethod.LINK);
        assertThat(FormAssignmentService.resolveDeliveryMethod(DeliveryMethod.LINK, null))
                .isEqualTo(DeliveryMethod.LINK);
        assertThat(FormAssignmentService.resolveDeliveryMethod(DeliveryMethod.EMAIL, "a@b.com"))
                .isEqualTo(DeliveryMethod.EMAIL);
    }
}
