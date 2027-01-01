package com.mynx.myca500.patient_forms.admin;

import com.mynx.myca500.patient_forms.dto.request.AdminGrantBonusRequest;
import com.mynx.myca500.patient_forms.dto.request.AdminRemoveCustomLimitRequest;
import com.mynx.myca500.patient_forms.dto.request.AdminSetCustomLimitRequest;
import com.mynx.myca500.patient_forms.dto.request.AdminSetPlanRequest;
import com.mynx.myca500.patient_forms.dto.response.AdminWorkspaceUsageResponse;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import com.mynx.myca500.patient_forms.service.FormUsageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
@RequiredArgsConstructor
@Transactional
public class UsageAdminApiService {

    private final UsageAdminService usageAdminService;
    private final FormUsageService formUsageService;
    private final WorkspaceRepository workspaceRepository;

    public AdminWorkspaceUsageResponse setPlan(User admin, String publicWorkspaceId, AdminSetPlanRequest request) {
        Workspace workspace = find(publicWorkspaceId);
        if (workspace.getPlan() == request.plan()) {
            throw new BusinessException(ErrorCode.ALREADY_ON_PLAN);
        }
        usageAdminService.setPlan(publicWorkspaceId, request.plan(),
                request.plan() == Plan.FREE ? null : request.billingInterval(), operator(admin, request.reason()));
        return toResponse(workspace);
    }

    public AdminWorkspaceUsageResponse setCustomLimit(User admin, String publicWorkspaceId,
                                                      AdminSetCustomLimitRequest request) {
        Workspace workspace = find(publicWorkspaceId);
        usageAdminService.setCustomLimit(publicWorkspaceId, request.monthlyLimit(), operator(admin, request.reason()));
        return toResponse(workspace);
    }

    public AdminWorkspaceUsageResponse removeCustomLimit(User admin, String publicWorkspaceId,
                                                         AdminRemoveCustomLimitRequest request) {
        Workspace workspace = find(publicWorkspaceId);
        usageAdminService.removeCustomLimit(publicWorkspaceId, operator(admin, request.reason()));
        return toResponse(workspace);
    }

    public AdminWorkspaceUsageResponse grantBonus(User admin, String publicWorkspaceId,
                                                  AdminGrantBonusRequest request) {
        Workspace workspace = find(publicWorkspaceId);
        usageAdminService.grantBonus(publicWorkspaceId, request.amount(), operator(admin, request.reason()));
        return toResponse(workspace);
    }

    private Workspace find(String publicWorkspaceId) {
        return workspaceRepository.findByPublicId(publicWorkspaceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.WORKSPACE_NOT_FOUND));
    }

    private static AdminOperator operator(User admin, String reason) {
        return AdminOperator.api(admin.getId(), admin.getEmail(), reason);
    }

    private AdminWorkspaceUsageResponse toResponse(Workspace workspace) {
        return AdminWorkspaceUsageResponse.from(workspace.getPublicId(), formUsageService.snapshot(workspace));
    }
}
