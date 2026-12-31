package com.mynx.myca500.patient_forms.controller;

import com.mynx.myca500.patient_forms.admin.UsageAdminApiService;
import com.mynx.myca500.patient_forms.dto.request.AdminGrantBonusRequest;
import com.mynx.myca500.patient_forms.dto.request.AdminRemoveCustomLimitRequest;
import com.mynx.myca500.patient_forms.dto.request.AdminSetCustomLimitRequest;
import com.mynx.myca500.patient_forms.dto.request.AdminSetPlanRequest;
import com.mynx.myca500.patient_forms.dto.response.AdminWorkspaceUsageResponse;
import com.mynx.myca500.patient_forms.service.CurrentUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


@RestController
@RequestMapping("/api/admin/workspaces/{workspaceId}")
@PreAuthorize("hasRole('FORMS_ADMIN')")
@RequiredArgsConstructor
public class UsageAdminController {

    private final CurrentUserService currentUserService;
    private final UsageAdminApiService usageAdminApiService;

    @PutMapping("/plan")
    public AdminWorkspaceUsageResponse setPlan(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                               @Valid @RequestBody AdminSetPlanRequest request) {
        return usageAdminApiService.setPlan(currentUserService.resolve(jwt), workspaceId, request);
    }

    @PutMapping("/custom-limit")
    public AdminWorkspaceUsageResponse setCustomLimit(@AuthenticationPrincipal Jwt jwt,
                                                      @PathVariable String workspaceId,
                                                      @Valid @RequestBody AdminSetCustomLimitRequest request) {
        return usageAdminApiService.setCustomLimit(currentUserService.resolve(jwt), workspaceId, request);
    }

    @DeleteMapping("/custom-limit")
    public AdminWorkspaceUsageResponse removeCustomLimit(@AuthenticationPrincipal Jwt jwt,
                                                         @PathVariable String workspaceId,
                                                         @Valid @ModelAttribute AdminRemoveCustomLimitRequest request) {
        return usageAdminApiService.removeCustomLimit(currentUserService.resolve(jwt), workspaceId, request);
    }

    @PostMapping("/bonuses")
    public AdminWorkspaceUsageResponse grantBonus(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                                  @Valid @RequestBody AdminGrantBonusRequest request) {
        return usageAdminApiService.grantBonus(currentUserService.resolve(jwt), workspaceId, request);
    }
}
