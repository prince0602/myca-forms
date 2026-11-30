package com.mynx.myca500.patient_forms.repository;


import com.mynx.myca500.patient_forms.entity.FormTemplate;
import com.mynx.myca500.patient_forms.enums.TemplateStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface FormTemplateRepository extends JpaRepository<FormTemplate, UUID> {

    Page<FormTemplate> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    Optional<FormTemplate> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    boolean existsByIdAndWorkspaceId(UUID id, UUID workspaceId);

    boolean existsByWorkspaceIdAndStatusAndNameIgnoreCase(UUID workspaceId, TemplateStatus status, String name);

    boolean existsByWorkspaceIdAndStatusAndNameIgnoreCaseAndIdNot(UUID workspaceId, TemplateStatus status,
                                                                  String name, UUID id);
}
