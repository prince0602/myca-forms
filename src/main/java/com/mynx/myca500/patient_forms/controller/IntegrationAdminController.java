package com.mynx.myca500.patient_forms.controller;

import com.mynx.myca500.patient_forms.admin.IntegrationAdminService;
import com.mynx.myca500.patient_forms.dto.request.AdminAttachAccessTokenRequest;
import com.mynx.myca500.patient_forms.dto.response.IntegrationConnectionResponse;
import com.mynx.myca500.patient_forms.service.CurrentUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/workspaces/{workspaceId}/integration")
@PreAuthorize("hasRole('FORMS_ADMIN')")
@RequiredArgsConstructor
public class IntegrationAdminController {

    private final CurrentUserService currentUserService;
    private final IntegrationAdminService integrationAdminService;

    @PutMapping("/access-token")
    public IntegrationConnectionResponse attachAccessToken(@AuthenticationPrincipal Jwt jwt,
                                                           @PathVariable String workspaceId,
                                                           @Valid @RequestBody AdminAttachAccessTokenRequest request) {
        return integrationAdminService.attachAccessToken(currentUserService.resolve(jwt), workspaceId, request);
    }
}
