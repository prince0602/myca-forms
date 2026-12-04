package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.SavedComponentRequest;
import com.mynx.myca500.patient_forms.dto.SavedComponentResponse;
import com.mynx.myca500.patient_forms.entity.SavedComponent;
import com.mynx.myca500.patient_forms.exception.ApiException;
import com.mynx.myca500.patient_forms.repository.SavedComponentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SavedComponentService {

    private final SavedComponentRepository components;

    @Transactional
    public SavedComponentResponse create(UUID workspaceId, SavedComponentRequest req, String userId) {
        if (components.existsByWorkspaceIdAndNameIgnoreCase(workspaceId, req.name())
                || components.existsByGlobalTrueAndNameIgnoreCase(req.name())) {
            throw ApiException.conflict("A component with this name already exists");
        }

        SavedComponent c = new SavedComponent();
        c.setWorkspaceId(workspaceId);
        c.setName(req.name());
        c.setContent(req.content());
        c.setFields(req.fields());
        c.setCreatedBy(userId);
        return toResponse(components.saveAndFlush(c));
    }

    @Transactional(readOnly = true)
    public List<SavedComponentResponse> list(UUID workspaceId) {
        return components.findAllVisibleToWorkspace(workspaceId).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public SavedComponentResponse get(UUID workspaceId, UUID id) {
        return toResponse(components.findVisibleToWorkspace(id, workspaceId)
                .orElseThrow(() -> notFound(id)));
    }

    @Transactional
    public void delete(UUID workspaceId, UUID id) {
        SavedComponent c = components.findVisibleToWorkspace(id, workspaceId).orElseThrow(() -> notFound(id));
        if (c.isGlobal()) {
            throw ApiException.conflict("Global components cannot be deleted");
        }
        components.delete(c);
    }

    private static ApiException notFound(UUID id) {
        return ApiException.notFound("Component not found: " + id);
    }

    private SavedComponentResponse toResponse(SavedComponent c) {
        return new SavedComponentResponse(c.getId().toString(), c.getName(), c.getContent(),
                c.getFields(), c.isGlobal(), c.getCreatedBy(), c.getCreatedAt());
    }
}
