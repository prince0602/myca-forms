package com.mynx.myca500.patient_forms.repository;

import com.mynx.myca500.patient_forms.entity.SavedComponent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SavedComponentRepository extends JpaRepository<SavedComponent, UUID> {

    boolean existsByWorkspaceIdAndNameIgnoreCase(UUID workspaceId, String name);

    boolean existsByGlobalTrueAndNameIgnoreCase(String name);

    @Query("""
            select c from SavedComponent c
            where c.workspaceId = :workspaceId or c.global = true
            order by c.global desc, upper(c.name) asc
            """)
    List<SavedComponent> findAllVisibleToWorkspace(@Param("workspaceId") UUID workspaceId);

    @Query("select c from SavedComponent c where c.id = :id and (c.workspaceId = :workspaceId or c.global = true)")
    Optional<SavedComponent> findVisibleToWorkspace(@Param("id") UUID id, @Param("workspaceId") UUID workspaceId);
}
