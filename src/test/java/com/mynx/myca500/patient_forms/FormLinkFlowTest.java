package com.mynx.myca500.patient_forms;

import com.mynx.myca500.patient_forms.config.ClockConfig;
import com.mynx.myca500.patient_forms.dto.EmailSentResponse;
import com.mynx.myca500.patient_forms.dto.FormLinkResponse;
import com.mynx.myca500.patient_forms.dto.request.RecipientDetails;
import com.mynx.myca500.patient_forms.dto.request.SendFormToRecipientRequest;
import com.mynx.myca500.patient_forms.dto.response.FormLinkViewResponse;
import com.mynx.myca500.patient_forms.dto.response.SendFormResponse;
import com.mynx.myca500.patient_forms.entity.*;
import com.mynx.myca500.patient_forms.enums.*;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.exception.FormLinkException;
import com.mynx.myca500.patient_forms.exception.ResourceCreationException;
import com.mynx.myca500.patient_forms.exception.ResourceNotFoundException;
import com.mynx.myca500.patient_forms.model.WorkspaceAccess;
import com.mynx.myca500.patient_forms.repository.*;
import com.mynx.myca500.patient_forms.service.*;
import com.mynx.myca500.patient_forms.validation.AnswerValidator;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Runs the real Liquibase migrations on an embedded PostgreSQL; transactions really commit.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({FormAssignmentService.class, FormLinkService.class, AuditService.class, RecipientService.class,
        PublicFormService.class, FormAccessResolver.class, ClockConfig.class})
class FormLinkFlowTest {

    private static final EmbeddedPostgres POSTGRES = startPostgres();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.environment-url", () -> "https://app.test");
        registry.add("forms.link.token-key", () -> Base64.getEncoder().encodeToString(new byte[32]));
    }

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Autowired FormAssignmentService assignments;
    @Autowired FormLinkService links;
    @Autowired RecipientService recipientService;
    @Autowired PublicFormService publicForms;
    @Autowired FormTemplateRepository templates;
    @Autowired FormTemplateVersionRepository versions;
    @Autowired SentFormRepository sentForms;
    @Autowired FormLinkRepository formLinks;
    @Autowired FormResponseRepository responses;
    @Autowired RecipientRepository recipients;
    @Autowired AuditEventRepository audits;
    @Autowired JdbcTemplate jdbc;

    @MockBean EmailService emailService;
    @MockBean FormUsageService formUsageService;
    @MockBean WorkspaceAccessService workspaceAccessService;
    @MockBean TemplateSchemaCache schemas;
    @MockBean AnswerValidator validator;
    @MockBean S3PresignedUrlService presigner;
    @MockBean ImageUrlResolver imageUrls;
    @MockBean FormUploadUrlResolver uploadUrls;
    @MockBean FormResponsePdfService pdfs;

    User user;
    UUID userId;
    UUID workspaceId;
    UUID templateId;

    @BeforeEach
    void seed() {
        userId = UUID.randomUUID();
        workspaceId = UUID.randomUUID();
        user = new User();
        user.setId(userId);
        String unique = userId.toString().replace("-", "");
        jdbc.update("insert into users (id, keycloak_user_id, account_id, email, onboarding_status) "
                        + "values (?, ?, ?, ?, 'COMPLETE')",
                userId, UUID.randomUUID(), unique.substring(0, 12), unique + "@test.dev");
        jdbc.update("insert into workspaces (id, public_id, name, account_type, plan, created_by, billing_anchor_at) "
                        + "values (?, ?, 'W', 'PERSONAL', 'FREE', ?, now())",
                workspaceId, unique.substring(0, 6), userId);

        Workspace workspace = new Workspace();
        workspace.setId(workspaceId);
        when(workspaceAccessService.requireMember(userId, "public")).thenReturn(new WorkspaceAccess(workspace, null));
        when(emailService.send(any())).thenReturn(new EmailSentResponse("m1"));

        FormTemplate template = new FormTemplate();
        template.setWorkspaceId(workspaceId);
        template.setName("Intake");
        template.setStatus(TemplateStatus.ACTIVE);
        template.setCurrentVersion(1);
        templateId = templates.save(template).getId();

        FormTemplateVersion version = new FormTemplateVersion();
        version.setTemplateId(templateId);
        version.setVersionNumber(1);
        version.setLabel("Intake");
        version.setFields(List.of());
        versions.save(version);
    }

    @Test
    void sendsWithoutEmailAndShowsTheSameLinkAgain() {
        FormLinkResponse created = send(null);

        assertThat(created.emailMessageId()).isNull();
        verifyNoInteractions(emailService);
        SentForm before = sentForm(created);

        FormLinkViewResponse view = view(created);

        assertThat(view.state()).isEqualTo(LinkState.ACTIVE);
        assertThat(view.link()).isEqualTo(created.link());
        assertThat(view.canRegenerate()).isTrue();
        assertThat(view.recipientEmail()).isNull();
        assertThat(sentForm(created)).usingRecursiveComparison().isEqualTo(before);
        assertThat(auditActions()).containsExactly(AuditAction.FORM_LINK_VIEWED);
    }

    @Test
    void closedFormsReturnNoLinkAndTheFirstStateWins() {
        FormLinkResponse created = send(null);
        Instant past = Instant.now().minusSeconds(60);

        update(created, sf -> sf.setExpiresAt(past));
        assertView(created, LinkState.EXPIRED, true);

        update(created, sf -> sf.setRevokedAt(past));
        assertView(created, LinkState.REVOKED, false);
        assertThatThrownBy(() -> regenerate(created, false))
                .extracting("errorCode").isEqualTo(ErrorCode.FORM_REVOKED);

        update(created, sf -> sf.setSubmittedAt(past));
        assertView(created, LinkState.SUBMITTED, false);
        assertThatThrownBy(() -> regenerate(created, false))
                .extracting("errorCode").isEqualTo(ErrorCode.FORM_ALREADY_SUBMITTED);
    }

    @Test
    void regenerationRejectsOldLinkAndNewLinkOpensTheDraft() {
        FormLinkResponse created = send(null);
        update(created, sf -> {
            sf.setStatus(SentFormStatus.IN_PROGRESS);
            sf.setExpiresAt(Instant.now().minusSeconds(60));
        });
        FormResponse draft = new FormResponse();
        draft.setSentFormId(UUID.fromString(created.sentFormId()));
        draft.setTemplateId(templateId);
        draft.setTemplateVersion(1);
        draft.setAnswers(Map.of("name", "Jane"));
        draft.setStatus("DRAFT");
        responses.save(draft);

        FormLinkViewResponse regenerated = regenerate(created, false);

        String newToken = token(regenerated.link());
        assertThat(newToken).isNotEqualTo(created.token());
        assertThatThrownBy(() -> links.findUsable(created.token()))
                .extracting("code").isEqualTo(FormLinkException.Code.LINK_REVOKED);
        assertThat(publicForms.open(newToken).answers()).containsEntry("name", "Jane");
        assertThat(view(created).link()).isEqualTo(regenerated.link());
        SentForm sf = sentForm(created);
        assertThat(sf.getTemplateVersion()).isEqualTo(1);
        assertThat(sf.getExpiresAt()).isAfter(Instant.now());
        assertThat(links.findUsable(newToken).getExpiresAt()).isEqualTo(sf.getExpiresAt());
        assertThat(auditActions()).contains(AuditAction.FORM_LINK_REGENERATED);
        assertThat(audits.findAll()).allSatisfy(event ->
                assertThat(String.valueOf(event.getDetails())).doesNotContain(newToken, "http"));
        verifyNoInteractions(formUsageService, emailService);
    }

    @Test
    void revocationIsReportedBeforeExpiry() {
        FormLinkResponse created = send(null);
        FormLink link = links.findUsable(created.token());
        link.setRevokedAt(Instant.now());
        link.setExpiresAt(Instant.now().minusSeconds(60));
        formLinks.save(link);

        assertThatThrownBy(() -> links.findUsable(created.token()))
                .extracting("code").isEqualTo(FormLinkException.Code.LINK_REVOKED);
    }

    @Test
    void failedEmailDuringRegenerationChangesNothing() {
        FormLinkResponse created = send("jane@test.dev");
        SentForm before = sentForm(created);
        doThrow(new ResourceCreationException("Failed to send email")).when(emailService).send(any());

        assertThatThrownBy(() -> regenerate(created, true)).isInstanceOf(ResourceCreationException.class);

        assertThat(sentForm(created)).usingRecursiveComparison().isEqualTo(before);
        assertThat(links.findUsable(created.token()).getRevokedAt()).isNull();
        assertThat(view(created).link()).isEqualTo(created.link());
        assertThat(auditActions()).containsOnly(AuditAction.FORM_LINK_VIEWED);
    }

    @Test
    void emailDeliveryWithoutAnAddressFailsAndChangesNothing() {
        FormLinkResponse created = send(null);

        assertThatThrownBy(() -> regenerate(created, true))
                .extracting("errorCode").isEqualTo(ErrorCode.RECIPIENT_EMAIL_MISSING);
        assertThat(links.findUsable(created.token()).getRevokedAt()).isNull();
    }

    @Test
    void sentFormOfAnotherTemplateIsNotFound() {
        FormLinkResponse created = send(null);

        assertThatThrownBy(() -> assignments.viewLink(workspaceId, UUID.randomUUID(),
                UUID.fromString(created.sentFormId()), userId)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void recipientsWithoutEmailAreReusedByNameAndDob() {
        LocalDate dob = LocalDate.of(1990, 1, 1);
        SendFormResponse first = sendForm(null, "Jane", "Doe", "  ", dob);

        assertThat(first.messageId()).isNull();
        assertThat(first.formUrl()).startsWith("https://app.test/forms/fill?token=");
        assertThat(sendForm(null, "jane", "DOE", null, dob).recipientId()).isEqualTo(first.recipientId());
        assertThat(sendForm(null, "Jane", "Doe", null, dob.plusDays(1)).recipientId())
                .isNotEqualTo(first.recipientId());
        verifyNoInteractions(emailService);
    }

    @Test
    void savedEmailIsNeverClearedByABlankValue() {
        LocalDate dob = LocalDate.of(1985, 5, 5);
        String id = sendForm(null, "Sam", "Poe", null, dob).recipientId();

        assertThat(sendForm(null, "Sam", "Poe", "Sam@Test.dev", dob).recipientId()).isEqualTo(id);
        assertThat(sendForm(null, "Sam", "Poe", "", dob).messageId()).isEqualTo("m1");
        SendFormResponse picked = sendForm(UUID.fromString(id), "Sam", "Poe", "", dob);

        assertThat(picked.recipientId()).isEqualTo(id);
        assertThat(recipients.findById(UUID.fromString(id)).orElseThrow().getEmail()).isEqualTo("sam@test.dev");
    }

    @Test
    void missingDobNeverMatchesARecipientWithEmailOnNameAlone() {
        String withEmail = sendForm(null, "John", "Roe", "john@test.dev", null).recipientId();
        String noEmail = sendForm(null, "John", "Roe", null, null).recipientId();

        assertThat(noEmail).isNotEqualTo(withEmail);
        assertThat(sendForm(null, "John", "Roe", null, null).recipientId()).isEqualTo(noEmail);
    }

    @Test
    void recipientWithoutEmailIsFoundButUnknownRecipientIsNot() {
        String id = sendForm(null, "No", "Mail", null, null).recipientId();

        assertThat(assignments.resolveRecipientEmail(workspaceId, id, null)).isNull();
        assertThatThrownBy(() -> assignments.resolveRecipientEmail(workspaceId, UUID.randomUUID().toString(), ""))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private SendFormResponse sendForm(UUID recipientId, String first, String last, String email, LocalDate dob) {
        return recipientService.sendForm(user, "public", new SendFormToRecipientRequest(templateId, 24,
                new RecipientDetails(first, last, email, null, null, dob), recipientId), "staff");
    }

    private FormLinkResponse send(String email) {
        return assignments.createLink(workspaceId, templateId, UUID.randomUUID().toString(), email, 24, "staff");
    }

    private FormLinkViewResponse view(FormLinkResponse created) {
        return assignments.viewLink(workspaceId, templateId, UUID.fromString(created.sentFormId()), userId);
    }

    private FormLinkViewResponse regenerate(FormLinkResponse created, boolean email) {
        return assignments.regenerateLink(workspaceId, templateId, UUID.fromString(created.sentFormId()), null,
                email, userId);
    }

    private void assertView(FormLinkResponse created, LinkState state, boolean canRegenerate) {
        FormLinkViewResponse view = view(created);
        assertThat(view.state()).isEqualTo(state);
        assertThat(view.link()).isNull();
        assertThat(view.canRegenerate()).isEqualTo(canRegenerate);
    }

    private SentForm sentForm(FormLinkResponse created) {
        return sentForms.findById(UUID.fromString(created.sentFormId())).orElseThrow();
    }

    private void update(FormLinkResponse created, Consumer<SentForm> change) {
        SentForm sf = sentForm(created);
        change.accept(sf);
        sentForms.save(sf);
    }

    private List<AuditAction> auditActions() {
        return audits.findAll().stream()
                .filter(event -> userId.equals(event.getActorUserId()))
                .map(AuditEvent::getAction)
                .toList();
    }

    private static String token(String link) {
        return link.substring(link.indexOf("token=") + "token=".length());
    }
}
