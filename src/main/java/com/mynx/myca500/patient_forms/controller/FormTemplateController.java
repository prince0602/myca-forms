package com.mynx.myca500.patient_forms.controller;


import com.mynx.myca500.patient_forms.dto.FormLinkRequest;
import com.mynx.myca500.patient_forms.dto.FormLinkResponse;
import com.mynx.myca500.patient_forms.dto.FormTemplateDetailResponse;
import com.mynx.myca500.patient_forms.dto.FormTemplateListItem;
import com.mynx.myca500.patient_forms.dto.Paginated;
import com.mynx.myca500.patient_forms.dto.PdfStatusResponse;
import com.mynx.myca500.patient_forms.dto.SaveFormTemplateRequest;
import com.mynx.myca500.patient_forms.dto.SavedComponentRequest;
import com.mynx.myca500.patient_forms.dto.SavedComponentResponse;
import com.mynx.myca500.patient_forms.dto.SentFormDailyCountsResponse;
import com.mynx.myca500.patient_forms.dto.SentFormListItem;
import com.mynx.myca500.patient_forms.dto.SentFormPreview;
import com.mynx.myca500.patient_forms.dto.request.RegenerateLinkRequest;
import com.mynx.myca500.patient_forms.dto.response.FormLinkViewResponse;
import com.mynx.myca500.patient_forms.exception.ValidationException;
import com.mynx.myca500.patient_forms.service.CurrentUserService;
import com.mynx.myca500.patient_forms.service.FormAssignmentService;
import com.mynx.myca500.patient_forms.service.FormResponsePdfService;
import com.mynx.myca500.patient_forms.service.FormTemplateService;
import com.mynx.myca500.patient_forms.service.SavedComponentService;
import com.mynx.myca500.patient_forms.service.SentFormQueryService;
import com.mynx.myca500.patient_forms.service.SentFormStatsService;
import com.mynx.myca500.patient_forms.service.TemplateImageFacade;
import com.mynx.myca500.patient_forms.service.WorkspaceAccessService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@CrossOrigin(origins = "*")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/form-templates")
@RequiredArgsConstructor
public class FormTemplateController {

    private static final String REQUEST_PART = "request";

    private final FormTemplateService service;
    private final TemplateImageFacade facade;
    private final SavedComponentService savedComponentService;
    private final FormAssignmentService formAssignmentService;
    private final SentFormQueryService sentFormQueryService;
    private final SentFormStatsService sentFormStatsService;
    private final FormResponsePdfService pdfService;
    private final CurrentUserService currentUserService;
    private final WorkspaceAccessService workspaceAccessService;

    @GetMapping
    public Paginated<FormTemplateListItem> list(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        return service.list(workspace(jwt, workspaceId), page, size);
    }

    @GetMapping("/{id}")
    public FormTemplateDetailResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                          @PathVariable UUID id) {
        return facade.get(workspace(jwt, workspaceId), id);
    }

    @PostMapping
    public ResponseEntity<FormTemplateDetailResponse> create(@AuthenticationPrincipal Jwt jwt,
                                                             @PathVariable String workspaceId,
                                                             @Valid @RequestBody SaveFormTemplateRequest request) {
        UUID ws = workspace(jwt, workspaceId);
        return ResponseEntity.ok(facade.create(ws, request, Map.of(), jwt.getSubject()));
    }

    @PutMapping("/{id}")
    public FormTemplateDetailResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                             @PathVariable UUID id,
                                             @Valid @RequestBody SaveFormTemplateRequest request) {
        UUID ws = workspace(jwt, workspaceId);
        return facade.update(ws, id, request, Map.of(), jwt.getSubject());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FormTemplateDetailResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String workspaceId,
            @RequestPart(REQUEST_PART) @Valid SaveFormTemplateRequest request,
            @RequestParam(required = false) MultiValueMap<String, MultipartFile> parts) {
        UUID ws = workspace(jwt, workspaceId);
        return ResponseEntity.ok(facade.create(ws, request, toFileMap(parts), jwt.getSubject()));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public FormTemplateDetailResponse update(@AuthenticationPrincipal Jwt jwt,
                                             @PathVariable String workspaceId,
                                             @PathVariable UUID id,
                                             @RequestPart(REQUEST_PART) @Valid SaveFormTemplateRequest request,
                                             @RequestParam(required = false) MultiValueMap<String, MultipartFile> parts) {
        UUID ws = workspace(jwt, workspaceId);
        return facade.update(ws, id, request, toFileMap(parts), jwt.getSubject());
    }

    @PostMapping("/{id}/activate")
    public FormTemplateDetailResponse activate(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                               @PathVariable UUID id) {
        return facade.render(service.activate(workspace(jwt, workspaceId), id));
    }

    @PostMapping("/{id}/deactivate")
    public FormTemplateDetailResponse deactivate(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                                 @PathVariable UUID id) {
        return facade.render(service.deactivate(workspace(jwt, workspaceId), id));
    }

    @PostMapping("/{id}/duplicate")
    public ResponseEntity<FormTemplateDetailResponse> duplicate(@AuthenticationPrincipal Jwt jwt,
                                                                @PathVariable String workspaceId,
                                                                @PathVariable UUID id) {
        UUID ws = workspace(jwt, workspaceId);
        return ResponseEntity.ok(facade.render(service.duplicate(ws, id, jwt.getSubject())));
    }

    @PostMapping("/{id}/links")
    public ResponseEntity<FormLinkResponse> createLink(@AuthenticationPrincipal Jwt jwt,
                                                       @PathVariable String workspaceId,
                                                       @PathVariable UUID id,
                                                       @Valid @RequestBody FormLinkRequest request) {
        UUID ws = workspace(jwt, workspaceId);
        FormLinkResponse body = formAssignmentService.createLink(ws, id, request.patientId(), request.email(),
                request.expiresInHours(), jwt.getSubject());
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @GetMapping("/sent-forms/daily-counts")
    public SentFormDailyCountsResponse sentFormDailyCounts(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String workspaceId,
            @RequestParam(required = false) UUID templateId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String timezone) {
        UUID ws = workspace(jwt, workspaceId);
        if (templateId != null) {
            service.requireInWorkspace(ws, templateId);
        }
        return sentFormStatsService.dailyCounts(ws, templateId, from, to, timezone);
    }

    @GetMapping("/{id}/sent-forms")
    public Paginated<SentFormListItem> sentForms(@AuthenticationPrincipal Jwt jwt,
                                                 @PathVariable String workspaceId,
                                                 @PathVariable UUID id,
                                                 @RequestParam(required = false) String recipientId,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        service.requireInWorkspace(workspace(jwt, workspaceId), id);
        return sentFormQueryService.list(id, recipientId, page, size);
    }

    @GetMapping("/{id}/sent-forms/{sentFormId}")
    public SentFormPreview sentFormPreview(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                           @PathVariable UUID id, @PathVariable UUID sentFormId) {
        service.requireInWorkspace(workspace(jwt, workspaceId), id);
        return sentFormQueryService.preview(id, sentFormId);
    }

    @GetMapping("/{id}/sent-forms/{sentFormId}/link")
    public FormLinkViewResponse sentFormLink(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                             @PathVariable UUID id, @PathVariable UUID sentFormId) {
        UUID userId = currentUserService.resolve(jwt).getId();
        UUID ws = workspaceAccessService.requireMember(userId, workspaceId).workspace().getId();
        service.requireInWorkspace(ws, id);
        return formAssignmentService.viewLink(ws, id, sentFormId, userId);
    }

    @PostMapping("/{id}/sent-forms/{sentFormId}/link/regenerate")
    public FormLinkViewResponse regenerateSentFormLink(
            @AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
            @PathVariable UUID id, @PathVariable UUID sentFormId,
            @Valid @RequestBody(required = false) RegenerateLinkRequest request) {
        UUID userId = currentUserService.resolve(jwt).getId();
        UUID ws = workspaceAccessService.requireMember(userId, workspaceId).workspace().getId();
        service.requireInWorkspace(ws, id);
        return formAssignmentService.regenerateLink(ws, id, sentFormId,
                request == null ? null : request.expiresInHours(),
                request != null && Boolean.TRUE.equals(request.email()), userId);
    }

    @PostMapping("/{id}/sent-forms/{sentFormId}/pdf/retry")
    public ResponseEntity<PdfStatusResponse> retrySentFormPdf(@AuthenticationPrincipal Jwt jwt,
                                                              @PathVariable String workspaceId,
                                                              @PathVariable UUID id, @PathVariable UUID sentFormId) {
        service.requireInWorkspace(workspace(jwt, workspaceId), id);
        return ResponseEntity.accepted().body(new PdfStatusResponse(pdfService.retry(id, sentFormId).name()));
    }

    @PostMapping("/component")
    public ResponseEntity<SavedComponentResponse> createComponent(@AuthenticationPrincipal Jwt jwt,
                                                                  @PathVariable String workspaceId,
                                                                  @Valid @RequestBody SavedComponentRequest request) {
        UUID ws = workspace(jwt, workspaceId);
        SavedComponentResponse body = savedComponentService.create(ws, request, jwt.getSubject());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(body.id()).toUri();
        return ResponseEntity.created(location).body(body);
    }

    @GetMapping("/component")
    public List<SavedComponentResponse> listComponents(@AuthenticationPrincipal Jwt jwt,
                                                       @PathVariable String workspaceId) {
        return savedComponentService.list(workspace(jwt, workspaceId));
    }

    @GetMapping("/component/{id}")
    public SavedComponentResponse getComponent(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                               @PathVariable UUID id) {
        return savedComponentService.get(workspace(jwt, workspaceId), id);
    }

    @DeleteMapping("/component/{id}")
    public ResponseEntity<Void> deleteComponent(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                                @PathVariable UUID id) {
        savedComponentService.delete(workspace(jwt, workspaceId), id);
        return ResponseEntity.noContent().build();
    }

    private UUID workspace(Jwt jwt, String publicWorkspaceId) {
        UUID userId = currentUserService.resolve(jwt).getId();
        return workspaceAccessService.requireMember(userId, publicWorkspaceId).workspace().getId();
    }

    private Map<String, MultipartFile> toFileMap(MultiValueMap<String, MultipartFile> parts) {
        Map<String, MultipartFile> files = new LinkedHashMap<>();
        if (parts != null) parts.forEach((ref, list) -> {
            if (REQUEST_PART.equals(ref)) return;
            if (list.size() != 1) throw new ValidationException("Duplicate upload part: " + ref);
            files.put(ref, list.get(0));
        });
        return files;
    }
}
