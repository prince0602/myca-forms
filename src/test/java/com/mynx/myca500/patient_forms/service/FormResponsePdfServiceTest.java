package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.config.PdfProperties;
import com.mynx.myca500.patient_forms.entity.FormResponse;
import com.mynx.myca500.patient_forms.entity.SentForm;
import com.mynx.myca500.patient_forms.enums.PdfStatus;
import com.mynx.myca500.patient_forms.event.FormSubmittedEvent;
import com.mynx.myca500.patient_forms.exception.ApiException;
import com.mynx.myca500.patient_forms.repository.FormResponseRepository;
import com.mynx.myca500.patient_forms.repository.SentFormRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FormResponsePdfServiceTest {

    static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    FormResponseRepository responses = mock(FormResponseRepository.class);
    SentFormRepository sentForms = mock(SentFormRepository.class);
    FormResponsePdfGenerator generator = mock(FormResponsePdfGenerator.class);
    S3PresignedUrlService presigner = mock(S3PresignedUrlService.class);
    PdfProperties props = PdfProperties.defaults();
    FormResponsePdfService service = new FormResponsePdfService(
            responses, sentForms, generator, presigner, props, Clock.fixed(NOW, ZoneOffset.UTC));

    FormResponse response;

    @BeforeEach
    void setUp() {
        response = new FormResponse();
        response.setId(UUID.randomUUID());
        response.setSentFormId(UUID.randomUUID());
        response.setStatus("SUBMITTED");
        response.setPdfStatus(PdfStatus.PENDING);
        ReflectionTestUtils.setField(response, "pdfAttempts", 1); // value after a successful claim
        when(responses.findById(response.getId())).thenReturn(Optional.of(response));
        when(responses.claimPdf(eq(response.getId()), any(), anyInt())).thenReturn(1);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        service.shutdown();
    }

    // --- one attempt -------------------------------------------------------------------------------------------

    @Test
    void successfulAttemptRecordsTheKeyFencedByAttempt() {
        when(generator.generate(response)).thenReturn("form-responses/x/response.pdf");

        service.run(response.getId());

        verify(responses).claimPdf(response.getId(), NOW, props.maxAttempts());
        verify(responses).completePdf(response.getId(), 1, "form-responses/x/response.pdf", NOW);
        verify(responses, never()).failPdf(any(), anyInt(), any(), any(), any());
    }

    @Test
    void attemptThatCannotBeClaimedDoesNothing() {
        when(responses.claimPdf(eq(response.getId()), any(), anyInt())).thenReturn(0); // done, running or not due

        service.run(response.getId());

        verifyNoInteractions(generator);
        verify(responses, never()).completePdf(any(), anyInt(), any(), any());
    }

    @Test
    void failureRecordsSafeCodeAndBackedOffNextAttempt() {
        when(generator.generate(response))
                .thenThrow(new FormResponsePdfGenerator.Failure("UPLOAD", new IOException("patient name in message")));

        service.run(response.getId());

        verify(responses).failPdf(eq(response.getId()), eq(1), eq(NOW), eq("UPLOAD:IOException"),
                any(Instant.class));
    }

    @Test
    void jdkErrorsAreRecordedAsFailuresInsteadOfLeavingTheJobProcessing() {
        // what a server without fontconfig throws from Java2D text calls
        when(generator.generate(response)).thenThrow(new InternalError("Fontconfig head is null"));

        service.run(response.getId());

        verify(responses).failPdf(eq(response.getId()), eq(1), eq(NOW), eq("UNEXPECTED:InternalError"),
                any(Instant.class));
    }

    @Test
    void outOfMemoryIsRecordedAndStillPropagates() {
        when(generator.generate(response)).thenThrow(new OutOfMemoryError("heap"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.run(response.getId()))
                .isInstanceOf(OutOfMemoryError.class);
        verify(responses).failPdf(eq(response.getId()), eq(1), eq(NOW), eq("UNEXPECTED:OutOfMemoryError"),
                any(Instant.class));
    }

    @Test
    void lastAttemptFailsPermanently() {
        ReflectionTestUtils.setField(response, "pdfAttempts", props.maxAttempts());
        when(generator.generate(response)).thenThrow(new IllegalStateException("boom"));

        service.run(response.getId());

        verify(responses).failPdf(eq(response.getId()), eq(props.maxAttempts()), eq(NOW),
                eq("UNEXPECTED:IllegalStateException"), isNull());
    }

    @Test
    void backoffDoublesWithJitterAndIsCapped() {
        assertThat(service.nextAttempt(1, NOW)).isBetween(NOW.plusSeconds(60), NOW.plusSeconds(66));
        assertThat(service.nextAttempt(2, NOW)).isBetween(NOW.plusSeconds(120), NOW.plusSeconds(132));
        assertThat(service.nextAttempt(4, NOW)).isBetween(NOW.plusSeconds(480), NOW.plusSeconds(528));
        assertThat(service.nextAttempt(props.maxAttempts(), NOW)).isNull();

        FormResponsePdfService capped = new FormResponsePdfService(responses, sentForms, generator, presigner,
                new PdfProperties(30, Duration.ofMinutes(1), Duration.ofHours(1), Duration.ofMinutes(10),
                        Duration.ofMinutes(1), Duration.ofMinutes(2), 20, 1, 1, 1, 1), Clock.systemUTC());
        assertThat(capped.nextAttempt(25, NOW)).isBetween(NOW.plus(Duration.ofHours(1)), NOW.plus(Duration.ofMinutes(66)));
    }

    // --- access (preview + patient view) -----------------------------------------------------------------------

    @Test
    void completedPdfIsServedAsPresignedUrlWithoutRendering() {
        ReflectionTestUtils.setField(response, "pdfKey", "form-responses/abc/response.pdf");
        when(presigner.createPreSignedGetUrl("form-responses/abc", "response.pdf")).thenReturn("https://signed");

        assertThat(service.access(response)).isEqualTo(new FormResponsePdfService.PdfAccess(PdfStatus.COMPLETED, "https://signed"));
        verify(responses, after(150).never()).claimPdf(any(), any(), anyInt());
    }

    @Test
    void draftsExposeNothing() {
        response.setStatus("DRAFT");

        assertThat(service.access(response)).isEqualTo(FormResponsePdfService.PdfAccess.NONE);
        assertThat(service.access(null)).isEqualTo(FormResponsePdfService.PdfAccess.NONE);
        verifyNoInteractions(presigner);
        verify(responses, after(150).never()).claimPdf(any(), any(), anyInt());
    }

    @Test
    void processingAndFailedJobsAreNeverTriggeredByAPreview() {
        response.setPdfStatus(PdfStatus.PROCESSING);
        assertThat(service.access(response).status()).isEqualTo(PdfStatus.PROCESSING);
        response.setPdfStatus(PdfStatus.FAILED);
        assertThat(service.access(response).status()).isEqualTo(PdfStatus.FAILED);

        verify(responses, after(150).never()).claimPdf(any(), any(), anyInt());
    }

    @Test
    void pendingOrPreFeatureResponseIsRenderedInTheBackground() {
        response.setPdfStatus(null);
        when(generator.generate(response)).thenReturn("k/response.pdf");

        assertThat(service.access(response)).isEqualTo(new FormResponsePdfService.PdfAccess(PdfStatus.PENDING, null));

        verify(responses, timeout(2_000)).completePdf(response.getId(), 1, "k/response.pdf", NOW);
    }

    @Test
    void concurrentPreviewsOfOneResponseQueueASingleRender() throws InterruptedException {
        CountDownLatch release = new CountDownLatch(1);
        when(generator.generate(response)).thenAnswer(i -> {
            release.await(2, TimeUnit.SECONDS);
            return "k/response.pdf";
        });

        for (int i = 0; i < 20; i++) service.access(response);
        release.countDown();

        verify(responses, timeout(2_000)).completePdf(any(), anyInt(), any(), any());
        verify(responses, after(200).times(1)).claimPdf(any(), any(), anyInt());
    }

    @Test
    void submitEventQueuesTheRender() {
        when(generator.generate(response)).thenReturn("k/response.pdf");

        service.onSubmitted(new FormSubmittedEvent(response.getSentFormId(), response.getId(), NOW));

        verify(responses, timeout(2_000)).completePdf(eq(response.getId()), eq(1), any(), any());
    }

    // --- recovery and retry ------------------------------------------------------------------------------------

    @Test
    void sweepRecoversExpiredLeasesAndQueuesDueJobs() {
        when(responses.findDuePdfJobs(any(), any(), anyInt(), any())).thenReturn(List.of(response.getId()));
        when(generator.generate(response)).thenReturn("k/response.pdf");

        service.sweep();

        verify(responses).expireStalePdfJobs(NOW.minus(props.processingTimeout()), NOW);
        verify(responses).findDuePdfJobs(eq(NOW), eq(NOW.minus(props.pendingGrace())), eq(props.maxAttempts()), any());
        verify(responses, timeout(2_000)).completePdf(eq(response.getId()), anyInt(), any(), any());
    }

    @Test
    void sweepSurvivesDatabaseErrors() {
        when(responses.expireStalePdfJobs(any(), any())).thenThrow(new RuntimeException("db down"));

        service.sweep(); // logged, not thrown: the scheduler must keep running
    }

    @Test
    void explicitRetryResetsAFailedJob() {
        SentForm form = new SentForm();
        form.setId(response.getSentFormId());
        form.setTemplateId(UUID.randomUUID());
        when(sentForms.findById(form.getId())).thenReturn(Optional.of(form));
        when(responses.findBySentFormId(form.getId())).thenReturn(Optional.of(response));
        when(responses.resetFailedPdf(response.getId())).thenReturn(1);
        when(generator.generate(response)).thenReturn("k/response.pdf");

        assertThat(service.retry(form.getTemplateId(), form.getId())).isEqualTo(PdfStatus.PENDING);
        verify(responses, timeout(2_000)).completePdf(eq(response.getId()), anyInt(), any(), any());
    }

    @Test
    void explicitRetryOfAJobThatIsNotFailedIsAConflict() {
        SentForm form = new SentForm();
        form.setId(response.getSentFormId());
        form.setTemplateId(UUID.randomUUID());
        response.setPdfStatus(PdfStatus.PROCESSING);
        when(sentForms.findById(form.getId())).thenReturn(Optional.of(form));
        when(responses.findBySentFormId(form.getId())).thenReturn(Optional.of(response));
        when(responses.resetFailedPdf(response.getId())).thenReturn(0);

        assertThatThrownBy(() -> service.retry(form.getTemplateId(), form.getId()))
                .isInstanceOf(ApiException.class).hasMessageContaining("PROCESSING");
    }

    @Test
    void explicitRetryChecksTheSentFormBelongsToTheTemplate() {
        SentForm form = new SentForm();
        form.setId(response.getSentFormId());
        form.setTemplateId(UUID.randomUUID());
        when(sentForms.findById(form.getId())).thenReturn(Optional.of(form));

        assertThatThrownBy(() -> service.retry(UUID.randomUUID(), form.getId()))
                .hasMessageContaining("Sent form not found");
        verify(responses, never()).resetFailedPdf(any());
    }
}
