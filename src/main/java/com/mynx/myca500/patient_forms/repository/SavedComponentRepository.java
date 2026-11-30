package com.mynx.myca500.patient_forms.repository;

import com.mynx.myca500.patient_forms.entity.SavedComponent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SavedComponentRepository extends JpaRepository<SavedComponent, UUID> {

    boolean existsByWorkspaceIdAndNameIgnoreCase(UUID workspaceId, String name);

    List<SavedComponent> findAllByWorkspaceIdOrderByNameAsc(UUID workspaceId);

    Optional<SavedComponent> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
}
