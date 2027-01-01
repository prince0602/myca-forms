package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.config.ImageProperties;
import com.mynx.myca500.patient_forms.config.PdfProperties;
import com.mynx.myca500.patient_forms.dto.FormFieldDto;
import com.mynx.myca500.patient_forms.entity.FormResponse;
import com.mynx.myca500.patient_forms.entity.FormTemplateVersion;
import com.mynx.myca500.patient_forms.entity.SentForm;
import com.mynx.myca500.patient_forms.enums.FieldType;
import com.mynx.myca500.patient_forms.repository.FormTemplateVersionRepository;
import com.mynx.myca500.patient_forms.repository.RecipientRepository;
import com.mynx.myca500.patient_forms.repository.SentFormRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static com.mynx.myca500.patient_forms.service.PdfTestSupport.field;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.fileInput;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.pdf;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.tab;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FormResponsePdfGeneratorTest {

    static final PDRectangle LANDSCAPE = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());

    SentFormRepository sentForms = mock(SentFormRepository.class);
    FormTemplateVersionRepository versions = mock(FormTemplateVersionRepository.class);
    RecipientRepository recipients = mock(RecipientRepository.class);
    S3Client s3 = mock(S3Client.class);
    S3PresignedUrlService presigner = mock(S3PresignedUrlService.class);
    PdfProperties props = PdfProperties.defaults();
    FormResponsePdfGenerator generator;

    /** S3 contents by key; a key mapped to an exception throws it. */
    Map<String, Object> bucket = new HashMap<>();
    List<String> fetched = new ArrayList<>();
    FormResponse response;
    String prefix;
    List<FormFieldDto> uploads = new ArrayList<>();
    Map<String, Object> answers = new LinkedHashMap<>();

    @BeforeEach
    void setUp() {
        build(props);
        SentForm form = new SentForm();
        form.setId(UUID.randomUUID());
        form.setTemplateId(UUID.randomUUID());
        form.setRecipientId("legacy-1");
        prefix = "public-uploads/" + form.getId() + "/";

        response = new FormResponse();
        response.setId(UUID.randomUUID());
        response.setSentFormId(form.getId());
        response.setTemplateId(form.getTemplateId());
        response.setTemplateVersion(1);
        response.setStatus("SUBMITTED");
        response.setSubmittedAt(Instant.parse("2026-11-28T10:00:00Z"));
        response.setAnswers(answers);

        FormTemplateVersion version = new FormTemplateVersion();
        version.setLabel("Intake");
        version.setFields(List.of(tab(uploads.toArray(FormFieldDto[]::new))));

        when(presigner.getBucketName()).thenReturn("bucket");
        when(sentForms.findById(form.getId())).thenReturn(Optional.of(form));
        when(versions.findByTemplateIdAndVersionNumber(form.getTemplateId(), 1)).thenAnswer(i -> {
            version.setFields(List.of(tab(uploads.toArray(FormFieldDto[]::new))));
            return Optional.of(version);
        });
        when(s3.getObject(any(Consumer.class))).thenAnswer(i -> {
            GetObjectRequest.Builder b = GetObjectRequest.builder();
            ((Consumer<GetObjectRequest.Builder>) i.getArgument(0)).accept(b);
            String key = b.build().key();
            fetched.add(key);
            Object content = bucket.get(key);
            if (content == null) throw NoSuchKeyException.builder().message("missing").build();
            if (content instanceof RuntimeException e) throw e;
            byte[] bytes = (byte[]) content;
            return new ResponseInputStream<>(GetObjectResponse.builder().contentLength((long) bytes.length).build(),
                    AbortableInputStream.create(new ByteArrayInputStream(bytes)));
        });
        when(s3.putObject(any(Consumer.class), any(RequestBody.class))).thenAnswer(i -> {
            PutObjectRequest.Builder b = PutObjectRequest.builder();
            ((Consumer<PutObjectRequest.Builder>) i.getArgument(0)).accept(b);
            storedContentType = b.build().contentType();
            try (InputStream in = ((RequestBody) i.getArgument(1)).contentStreamProvider().newStream()) {
                stored = in.readAllBytes();
            }
            return null;
        });
    }

    byte[] stored;
    String storedContentType;

    private void build(PdfProperties p) {
        generator = new FormResponsePdfGenerator(sentForms, versions, recipients,
                new FormResponsePdfRenderer(PdfTestSupport.engine()), s3, presigner, p,
                new ImageProperties(5_242_880, Duration.ofMinutes(60), 100));
    }

    private void upload(String fieldId, String label, String fileName, Object content) {
        uploads.add(field(fieldId, FieldType.INPUT, label, fileInput(), List.of()));
        answers.put(fieldId, prefix + fileName);
        if (content != null) bucket.put(prefix + fileName, content);
    }

    @Test
    void appendsPatientPdfsKeepingPageSizeAndOrientation() throws IOException {
        upload("card", "Insurance card", "card.pdf", pdf(PDRectangle.A4, LANDSCAPE));
        upload("referral", "Referral", "referral.pdf", pdf(PDRectangle.LETTER));

        String key = generator.generate(response);

        assertThat(key).isEqualTo("form-responses/" + response.getSentFormId() + "/response.pdf");
        try (PDDocument stored = Loader.loadPDF(uploaded())) {
            int n = stored.getNumberOfPages();
            assertThat(n).isGreaterThanOrEqualTo(4);
            // Form page(s) first, then the attachments in the order the form numbers them.
            assertThat(size(stored.getPage(n - 3))).isEqualTo(size(PDRectangle.A4));
            assertThat(size(stored.getPage(n - 2))).isEqualTo(size(LANDSCAPE));
            assertThat(size(stored.getPage(n - 1))).isEqualTo(size(PDRectangle.LETTER));
        }
        assertThat(text(uploaded())).contains(
                "Attachment 1 (card.pdf, 2 pages) is appended after the form.",
                "Attachment 2 (referral.pdf, 1 page) is appended after the form.");
    }

    @Test
    void unusableAttachmentsAreListedWithReasonsAndTheRestStillMerges() throws IOException {
        upload("good", "Good", "good.pdf", pdf(PDRectangle.A4));
        upload("locked", "Locked", "locked.pdf", encrypted());
        upload("broken", "Broken", "broken.pdf", "%PDF-1.7 this is not really a pdf".getBytes());
        upload("fake", "Fake", "fake.pdf", "GIF89a".getBytes());
        upload("gone", "Gone", "gone.pdf", null);

        generator.generate(response);

        String text = text(uploaded());
        assertThat(text).contains(
                "Attachment 1 (good.pdf, 1 page) is appended after the form.",
                "locked.pdf. Not included in this PDF: it is password-protected or encrypted.",
                "broken.pdf. Not included in this PDF: it is damaged or not a valid PDF.",
                "fake.pdf. Not included in this PDF: it is not a valid PDF.",
                "gone.pdf. Not included in this PDF: the file could not be found.");
    }

    @Test
    void enforcesSizeAndPageLimits() throws IOException {
        build(new PdfProperties(5, Duration.ofMinutes(1), Duration.ofHours(1), Duration.ofMinutes(10),
                Duration.ofMinutes(1), Duration.ofMinutes(2), 20, 2_000_000, 2, 3, 25_000_000));
        upload("big", "Big", "big.pdf", new byte[2_000_001]);
        upload("long", "Long", "long.pdf", pdf(PDRectangle.A4, PDRectangle.A4, PDRectangle.A4));
        upload("first", "First", "first.pdf", pdf(PDRectangle.A4, PDRectangle.A4));
        upload("second", "Second", "second.pdf", pdf(PDRectangle.A4, PDRectangle.A4));

        generator.generate(response);

        String text = text(uploaded()).replaceAll("\\s+", " ");
        assertThat(text).contains(
                "big.pdf. Not included in this PDF: it is larger than 2 MB.",
                "long.pdf. Not included in this PDF: it has more than 2 pages.",
                "Attachment 1 (first.pdf, 2 pages)",
                "second.pdf. Not included in this PDF: the attachment page limit for this form (3 pages) was reached.");
    }

    @Test
    void onlyThisFormsOwnUploadsAreEverRead() throws IOException {
        uploads.add(field("other", FieldType.INPUT, "Other", fileInput(), List.of()));
        answers.put("other", "public-uploads/" + UUID.randomUUID() + "/stolen.pdf");
        uploads.add(field("sig", FieldType.SIGNATURE, "Signature", fileInput(), List.of()));
        answers.put("sig", "001/template-image.png");

        generator.generate(response);

        assertThat(fetched).isEmpty();
        assertThat(text(uploaded())).contains("stolen.pdf. Not included in this PDF: it is not a file uploaded with this form.");
    }

    @Test
    void transientStorageErrorFailsTheJobInsteadOfStoringAnIncompletePdf() {
        upload("card", "Card", "card.pdf", S3Exception.builder().statusCode(503).message("slow down").build());

        assertThatThrownBy(() -> generator.generate(response))
                .isInstanceOf(FormResponsePdfGenerator.Failure.class)
                .satisfies(e -> assertThat(((FormResponsePdfGenerator.Failure) e).code()).isEqualTo("ASSET_READ:S3Exception"));
        verify(s3, never()).putObject(any(Consumer.class), any(RequestBody.class));
    }

    @Test
    void activeContentIsStrippedButPagesAreKept() throws IOException {
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage(PDRectangle.A4));
            doc.getDocumentCatalog().setOpenAction(new PDActionJavaScript("app.alert('x')"));
            COSDictionary names = new COSDictionary();
            names.setItem(COSName.JAVA_SCRIPT, new COSDictionary());
            doc.getDocumentCatalog().getCOSObject().setItem(COSName.NAMES, names);

            FormResponsePdfGenerator.stripActiveContent(doc);

            assertThat(doc.getDocumentCatalog().getCOSObject().containsKey(COSName.OPEN_ACTION)).isFalse();
            assertThat(names.containsKey(COSName.JAVA_SCRIPT)).isFalse();
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
        }
    }

    @Test
    void largeUploadedPhotosAreDownscaledBeforeEmbeddingAndSmallImagesAreKept() throws IOException {
        byte[] big = PdfTestSupport.png(PdfTestSupport.whiteImage(4000, 3000));
        String uri = FormResponsePdfGenerator.embeddable(big, "image/png", 25_000_000);

        assertThat(uri).startsWith("data:image/jpeg;base64,");
        java.awt.image.BufferedImage embedded = javax.imageio.ImageIO.read(new ByteArrayInputStream(
                java.util.Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1))));
        assertThat(embedded.getWidth()).isEqualTo(FormResponsePdfGenerator.EMBED_MAX_SIDE);
        assertThat(embedded.getHeight()).isEqualTo(1200);

        byte[] small = PdfTestSupport.png(PdfTestSupport.whiteImage(240, 80));
        assertThat(FormResponsePdfGenerator.embeddable(small, "image/png", 25_000_000))
                .isEqualTo("data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(small));

        assertThat(FormResponsePdfGenerator.embeddable(big, "image/png", 1_000_000)).isNull(); // pixel limit
        assertThat(FormResponsePdfGenerator.embeddable("not an image".getBytes(), "image/png", 25_000_000)).isNull();
    }

    @Test
    void storedPdfIsNamedAfterTheTemplate() {
        assertThat(FormResponsePdfGenerator.contentDisposition("Genesis PM Intake Forms"))
                .isEqualTo("inline; filename=\"Genesis PM Intake Forms.pdf\"; filename*=UTF-8''Genesis%20PM%20Intake%20Forms.pdf");
        // accents kept in filename*, stripped from the ASCII fallback; header-breaking characters removed
        assertThat(FormResponsePdfGenerator.contentDisposition("Formulario de Admisión \"v2\"/Español"))
                .isEqualTo("inline; filename=\"Formulario de Admision v2 Espanol.pdf\"; "
                        + "filename*=UTF-8''Formulario%20de%20Admisi%C3%B3n%20v2%20Espa%C3%B1ol.pdf");
        assertThat(FormResponsePdfGenerator.contentDisposition("  ")).startsWith("inline; filename=\"form-response.pdf\"");
    }

    @Test
    void copyIsBoundedSoOversizedStreamsStopEarly() throws IOException {
        InputStream endless = new InputStream() {
            @Override public int read() { return 1; }
        };
        var file = java.nio.file.Files.createTempFile("bounded", ".bin");
        try {
            assertThat(FormResponsePdfGenerator.copyBounded(endless, file, 100_000)).isEqualTo(100_001);
        } finally {
            java.nio.file.Files.deleteIfExists(file);
        }
    }

    /** The stored PDF, read during putObject as S3 does; the job deletes its temp files right after. */
    private byte[] uploaded() {
        verify(s3).putObject(any(Consumer.class), any(RequestBody.class));
        assertThat(storedContentType).isEqualTo("application/pdf");
        return stored;
    }

    private static String size(PDPage page) {
        return size(page.getMediaBox());
    }

    private static String size(PDRectangle r) {
        return Math.round(r.getWidth()) + "x" + Math.round(r.getHeight());
    }

    private static byte[] encrypted() throws IOException {
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage(PDRectangle.A4));
            StandardProtectionPolicy policy = new StandardProtectionPolicy("owner", "user", new AccessPermission());
            policy.setEncryptionKeyLength(128);
            doc.protect(policy);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }
}
