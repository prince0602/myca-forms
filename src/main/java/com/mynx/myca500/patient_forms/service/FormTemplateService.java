package com.mynx.myca500.patient_forms.service;


import com.mynx.myca500.patient_forms.dto.FormFieldDto;
import com.mynx.myca500.patient_forms.dto.FormTemplateDetailResponse;
import com.mynx.myca500.patient_forms.dto.FormTemplateListItem;
import com.mynx.myca500.patient_forms.dto.FormTemplatePayload;
import com.mynx.myca500.patient_forms.dto.Paginated;
import com.mynx.myca500.patient_forms.dto.SaveFormTemplateRequest;
import com.mynx.myca500.patient_forms.entity.FormTemplate;
import com.mynx.myca500.patient_forms.entity.FormTemplateVersion;
import com.mynx.myca500.patient_forms.enums.SaveMode;
import com.mynx.myca500.patient_forms.enums.TemplateStatus;
import com.mynx.myca500.patient_forms.exception.ApiException;
import com.mynx.myca500.patient_forms.repository.FormTemplateRepository;
import com.mynx.myca500.patient_forms.repository.FormTemplateVersionRepository;
import com.mynx.myca500.patient_forms.repository.SentFormRepository;
import com.mynx.myca500.patient_forms.validation.FormTemplateValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class FormTemplateService {

    static final String NAME_IN_USE = "Name already in use by an active template";
    static final String STALE = "This template has changed. Please reload it and re-apply your changes.";

    private final FormTemplateRepository templates;
    private final FormTemplateVersionRepository versions;
    private final SentFormRepository sentForms;
    private final FormTemplateValidator validator;
    private final FormTemplateMapper mapper;


    @Transactional(readOnly = true)
    public Paginated<FormTemplateListItem> list(UUID workspaceId, int page, int size) {

        PageRequest pageable = PageRequest.of(
                Math.max(page - 1, 0),
                Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "updatedAt")
        );

        Page<FormTemplate> result = templates.findByWorkspaceId(workspaceId, pageable);

        Map<UUID, Long> sentCounts = sentCounts(result.getContent());

        List<FormTemplateListItem> items = result.getContent()
                .stream()
                .map(t -> mapper.toListItem(t, sentCounts.getOrDefault(t.getId(), 0L)))
                .toList();

        return new Paginated<>(items, result.getTotalElements());

    }


    private Map<UUID, Long> sentCounts(List<FormTemplate> page) {
        if (page.isEmpty()) return Map.of();
        List<UUID> ids = page.stream().map(FormTemplate::getId).toList();
        return sentForms.countByTemplateIds(ids).stream()
                .collect(Collectors.toMap(SentFormRepository.TemplateSentCount::getTemplateId,
                        SentFormRepository.TemplateSentCount::getTotal));
    }

    @Transactional(readOnly = true)
    public FormTemplateDetailResponse get(UUID workspaceId, UUID id) {
        FormTemplate t = find(workspaceId, id);
        return mapper.toDetail(t, currentVersion(t));
    }


    @Transactional
    public FormTemplateDetailResponse create(UUID workspaceId, SaveFormTemplateRequest req, String userId) {

        FormTemplatePayload p = req.payload();
        List<FormFieldDto> fields = validator.validateAndNormalize(p);
        boolean activate = req.mode() == SaveMode.SAVE_AND_ACTIVATE;
        if (activate && templates.existsByWorkspaceIdAndStatusAndNameIgnoreCase(workspaceId, TemplateStatus.ACTIVE, p.label())) {
            throw ApiException.conflict(NAME_IN_USE);
        }

        FormTemplate t = new FormTemplate();
        t.setWorkspaceId(workspaceId);
        t.setName(p.label());
        t.setDescription(p.description());
        t.setStatus(activate ? TemplateStatus.ACTIVE : TemplateStatus.INACTIVE);
        t.setCreatedBy(userId);
        t.setUpdatedBy(userId);
        t.setCurrentVersion(1);
        templates.saveAndFlush(t);

        return mapper.toDetail(t, saveVersion(t, p, fields));

    }

    @Transactional
    public FormTemplateDetailResponse update(UUID workspaceId, UUID id, SaveFormTemplateRequest req, String userId) {
        FormTemplate t = find(workspaceId, id);
        if (req.baseVersion() == null) {
            throw ApiException.badRequest(List.of("baseVersion is required when editing a template"));
        }
        if (req.baseVersion() != t.getCurrentVersion()) {
            throw ApiException.conflict(STALE);
        }

        FormTemplatePayload p = req.payload();
        List<FormFieldDto> fields = validator.validateAndNormalize(p);
        boolean activate = req.mode() == SaveMode.SAVE_AND_ACTIVATE;
        if ((activate || t.getStatus() == TemplateStatus.ACTIVE) && nameTakenByOther(workspaceId, p.label(), id)) {
            throw ApiException.conflict(NAME_IN_USE);
        }

        t.setName(p.label());
        t.setDescription(p.description());
        t.setCurrentVersion(t.getCurrentVersion() + 1);
        t.setUpdatedBy(userId);
        if (activate) {
            t.setStatus(TemplateStatus.ACTIVE);
        }
        templates.saveAndFlush(t);

        return mapper.toDetail(t, saveVersion(t, p, fields));

    }

    @Transactional
    public FormTemplateDetailResponse activate(UUID workspaceId, UUID id) {

        FormTemplate t = find(workspaceId, id);
        if (t.getStatus() != TemplateStatus.ACTIVE) {
            if (nameTakenByOther(workspaceId, t.getName(), id)) {
                throw ApiException.conflict(NAME_IN_USE);
            }
            t.setStatus(TemplateStatus.ACTIVE);
            templates.saveAndFlush(t);
        }
        return mapper.toDetail(t, currentVersion(t));

    }

    @Transactional
    public FormTemplateDetailResponse deactivate(UUID workspaceId, UUID id) {

        FormTemplate t = find(workspaceId, id);
        if (t.getStatus() != TemplateStatus.INACTIVE) {
            t.setStatus(TemplateStatus.INACTIVE);
            templates.saveAndFlush(t);
        }
        return mapper.toDetail(t, currentVersion(t));

    }

    @Transactional
    public FormTemplateDetailResponse duplicate(UUID workspaceId, UUID id, String userId) {
        FormTemplate source = find(workspaceId, id);
        FormTemplateVersion sourceVersion = currentVersion(source);

        FormTemplate copy = new FormTemplate();
        copy.setWorkspaceId(workspaceId);
        copy.setCreatedBy(userId);
        copy.setUpdatedBy(userId);
        copy.setName(source.getName() + " - copy");
        copy.setDescription(source.getDescription());
        copy.setStatus(TemplateStatus.INACTIVE);
        copy.setCurrentVersion(1);
        templates.saveAndFlush(copy);

        FormTemplateVersion v = new FormTemplateVersion();
        v.setTemplateId(copy.getId());
        v.setVersionNumber(1);
        v.setLabel(copy.getName());
        v.setDescription(sourceVersion.getDescription());
        v.setExpirationHours(sourceVersion.getExpirationHours());
        v.setFields(sourceVersion.getFields());
        return mapper.toDetail(copy, versions.save(v));

    }


    public void requireInWorkspace(UUID workspaceId, UUID id) {
        if (!templates.existsByIdAndWorkspaceId(id, workspaceId)) {
            throw ApiException.notFound("Template not found: " + id);
        }
    }

    private FormTemplate find(UUID workspaceId, UUID id) {
        return templates.findByIdAndWorkspaceId(id, workspaceId).orElseThrow(() -> ApiException.notFound("Template not found: " + id));
    }

    private FormTemplateVersion currentVersion(FormTemplate t) {
        return versions.findByTemplateIdAndVersionNumber(t.getId(), t.getCurrentVersion())
                .orElseThrow(() -> new IllegalStateException(
                        "Missing version " + t.getCurrentVersion() + " for template " + t.getId()));
    }

    private boolean nameTakenByOther(UUID workspaceId, String name, UUID selfId) {
        return templates.existsByWorkspaceIdAndStatusAndNameIgnoreCaseAndIdNot(workspaceId, TemplateStatus.ACTIVE, name, selfId);
    }

    private FormTemplateVersion saveVersion(FormTemplate t, FormTemplatePayload p, List<FormFieldDto> fields) {
        FormTemplateVersion v = new FormTemplateVersion();
        v.setTemplateId(t.getId());
        v.setVersionNumber(t.getCurrentVersion());
        v.setLabel(p.label());
        v.setDescription(p.description());
        v.setExpirationHours(p.expirationHours());
        v.setFields(fields);
        return versions.save(v);
    }
}
