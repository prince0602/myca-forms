package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.FormLinkResponse;
import com.mynx.myca500.patient_forms.dto.request.RecipientDetails;
import com.mynx.myca500.patient_forms.dto.request.SendFormToRecipientRequest;
import com.mynx.myca500.patient_forms.dto.response.SendFormResponse;
import com.mynx.myca500.patient_forms.entity.Recipient;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.enums.DeliveryMethod;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.model.WorkspaceAccess;
import com.mynx.myca500.patient_forms.repository.RecipientRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RecipientServiceTest {

    private static final UUID WS = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID TEMPLATE = UUID.randomUUID();
    private static final LocalDate DOB = LocalDate.of(1980, 5, 17);

    @Mock RecipientRepository recipientRepository;
    @Mock WorkspaceAccessService workspaceAccessService;
    @Mock FormAssignmentService formAssignmentService;

    RecipientService service;
    User user;

    @BeforeEach
    void setUp() {
        service = new RecipientService(recipientRepository, workspaceAccessService, formAssignmentService,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
        user = new User();
        user.setId(USER);
        Workspace workspace = new Workspace();
        workspace.setId(WS);
        when(workspaceAccessService.requireMember(USER, "pub")).thenReturn(new WorkspaceAccess(workspace, null));
        when(recipientRepository.saveAndFlush(any(Recipient.class))).thenAnswer(inv -> {
            Recipient r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(UUID.randomUUID());
            }
            return r;
        });
        when(recipientRepository.save(any(Recipient.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static RecipientDetails details(String email, LocalDate dob) {
        return new RecipientDetails("Jane", "Doe", email, null, null, dob);
    }

    private static Recipient saved(String email, LocalDate dob) {
        Recipient r = new Recipient();
        r.setId(UUID.randomUUID());
        r.setWorkspaceId(WS);
        r.setFirstName("Jane");
        r.setLastName("Doe");
        r.setEmail(email);
        r.setDob(dob);
        return r;
    }

    private static FormLinkResponse link(DeliveryMethod method) {
        return new FormLinkResponse(UUID.randomUUID().toString(), TEMPLATE.toString(), 1, "tok",
                "https://app.test/forms/fill?token=tok", Instant.parse("2026-01-04T00:00:00Z"),
                method == DeliveryMethod.EMAIL ? "msg" : null, method);
    }

    @Test
    void blankEmailIsNormalizedToNull() {
        assertThat(details("   ", DOB).email()).isNull();
    }

    @Test
    void upsertWithoutEmail_requiresDob() {
        assertThatThrownBy(() -> service.upsert(WS, USER, details(null, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.RECIPIENT_DOB_REQUIRED);
        verify(recipientRepository, never()).saveAndFlush(any());
    }

    @Test
    void upsertWithoutEmail_reusesExistingNameAndDobMatch() {
        Recipient existing = saved(null, DOB);
        when(recipientRepository.findNoEmailIdentity(WS, "Jane", "Doe", DOB)).thenReturn(Optional.of(existing));

        Recipient result = service.upsert(WS, USER, new RecipientDetails(" Jane ", "Doe ", null, null, null, DOB));

        assertThat(result).isSameAs(existing);
        verify(recipientRepository, never()).saveAndFlush(any());
    }

    @Test
    void upsertWithoutEmail_createsRecipientWithNullEmail() {
        when(recipientRepository.findNoEmailIdentity(WS, "Jane", "Doe", DOB)).thenReturn(Optional.empty());

        Recipient result = service.upsert(WS, USER, details(null, DOB));

        assertThat(result.getId()).isNotNull();
        assertThat(result.getEmail()).isNull();
        assertThat(result.getDob()).isEqualTo(DOB);
        assertThat(result.getCreatedBy()).isEqualTo(USER);
        verify(recipientRepository, never()).findIdentity(any(), any(), any(), any());
    }

    @Test
    void upsertWithEmail_keepsExistingIdentityMatching() {
        Recipient existing = saved("jane@x.com", null);
        when(recipientRepository.findIdentity(WS, "jane@x.com", "Jane", "Doe")).thenReturn(Optional.of(existing));

        Recipient result = service.upsert(WS, USER, details("Jane@X.com", null));

        assertThat(result).isSameAs(existing);
    }

    @Test
    void usePicked_blankEmailKeepsSavedEmail() {
        Recipient picked = saved("jane@x.com", null);
        when(recipientRepository.findByIdAndWorkspaceId(picked.getId(), WS)).thenReturn(Optional.of(picked));

        Recipient result = service.usePicked(WS, USER, picked.getId(), details("", null));

        assertThat(result).isSameAs(picked);
        assertThat(result.getEmail()).isEqualTo("jane@x.com");
        verify(recipientRepository, never()).findIdentity(any(), any(), any(), any());
    }

    @Test
    void usePicked_noEmailAnywhereRequiresDob() {
        Recipient picked = saved(null, null);
        when(recipientRepository.findByIdAndWorkspaceId(picked.getId(), WS)).thenReturn(Optional.of(picked));

        assertThatThrownBy(() -> service.usePicked(WS, USER, picked.getId(), details(null, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.RECIPIENT_DOB_REQUIRED);
    }

    @Test
    void usePicked_noEmailUsesSavedDob() {
        Recipient picked = saved(null, DOB);
        when(recipientRepository.findByIdAndWorkspaceId(picked.getId(), WS)).thenReturn(Optional.of(picked));

        assertThat(service.usePicked(WS, USER, picked.getId(), details(null, null))).isSameAs(picked);
    }

    @Test
    void sendForm_withoutEmail_returnsLink() {
        when(recipientRepository.findNoEmailIdentity(WS, "Jane", "Doe", DOB)).thenReturn(Optional.empty());
        when(formAssignmentService.createLinkForWorkspace(eq(WS), eq(TEMPLATE), anyString(), isNull(), isNull(),
                isNull(), eq("sub"))).thenReturn(link(DeliveryMethod.LINK));

        SendFormResponse response = service.sendForm(user, "pub",
                new SendFormToRecipientRequest(TEMPLATE, null, details(null, DOB), null, null), "sub");

        assertThat(response.deliveryMethod()).isEqualTo(DeliveryMethod.LINK);
        assertThat(response.formUrl()).isEqualTo("https://app.test/forms/fill?token=tok");
        assertThat(response.messageId()).isNull();
        verify(recipientRepository).markSent(eq(UUID.fromString(response.recipientId())), any());
    }

    @Test
    void sendForm_withEmail_passesEmailAndMethod() {
        Recipient existing = saved("jane@x.com", null);
        when(recipientRepository.findIdentity(WS, "jane@x.com", "Jane", "Doe")).thenReturn(Optional.of(existing));
        when(formAssignmentService.createLinkForWorkspace(WS, TEMPLATE, existing.getId().toString(), "jane@x.com",
                null, null, "sub")).thenReturn(link(DeliveryMethod.EMAIL));

        SendFormResponse response = service.sendForm(user, "pub",
                new SendFormToRecipientRequest(TEMPLATE, null, details("jane@x.com", null), null, null), "sub");

        assertThat(response.deliveryMethod()).isEqualTo(DeliveryMethod.EMAIL);
        assertThat(response.messageId()).isEqualTo("msg");
        assertThat(response.recipientId()).isEqualTo(existing.getId().toString());
    }

    @Test
    void sendForm_pickedRecipientWithBlankEmail_usesSavedEmail() {
        Recipient picked = saved("jane@x.com", null);
        when(recipientRepository.findByIdAndWorkspaceId(picked.getId(), WS)).thenReturn(Optional.of(picked));
        when(formAssignmentService.createLinkForWorkspace(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(link(DeliveryMethod.EMAIL));

        service.sendForm(user, "pub",
                new SendFormToRecipientRequest(TEMPLATE, null, details(null, null), picked.getId(), null), "sub");

        ArgumentCaptor<String> email = ArgumentCaptor.forClass(String.class);
        verify(formAssignmentService).createLinkForWorkspace(eq(WS), eq(TEMPLATE), eq(picked.getId().toString()),
                email.capture(), isNull(), isNull(), eq("sub"));
        assertThat(email.getValue()).isEqualTo("jane@x.com");
    }

    @Test
    void sendForm_emailMethodWithoutEmail_failsBeforeCreatingRecipient() {
        assertThatThrownBy(() -> service.sendForm(user, "pub",
                new SendFormToRecipientRequest(TEMPLATE, null, details(null, DOB), null, DeliveryMethod.EMAIL),
                "sub"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.RECIPIENT_EMAIL_REQUIRED);

        verify(recipientRepository, never()).saveAndFlush(any());
        verifyNoInteractions(formAssignmentService);
    }
}
