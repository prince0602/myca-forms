package com.mynx.myca500.patient_forms.controller;

import com.mynx.myca500.patient_forms.dto.request.ActivateIntegrationRequest;
//import com.mynx.myca500.patient_forms.dto.request.CompleteLinkSessionRequest;
import com.mynx.myca500.patient_forms.dto.response.IntegrationConnectionResponse;
import com.mynx.myca500.patient_forms.dto.response.IntegrationsResponse;
//import com.mynx.myca500.patient_forms.dto.response.LinkSessionResponse;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.service.CurrentUserService;
import com.mynx.myca500.patient_forms.service.IntegrationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/integrations")
@RequiredArgsConstructor
public class IntegrationController {

    private final CurrentUserService currentUserService;
    private final IntegrationService integrationService;

    @GetMapping
    public IntegrationsResponse overview(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId) {
        User user = currentUserService.resolve(jwt);
        return integrationService.overview(user, workspaceId);
    }

    @PostMapping("/activations")
    @ResponseStatus(HttpStatus.CREATED)
    public IntegrationConnectionResponse activate(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                                  @Valid @RequestBody ActivateIntegrationRequest request) {
        User user = currentUserService.resolve(jwt);
        return integrationService.activate(user, workspaceId, request);
    }


//    @PostMapping("/{connectionId}/link-session")
//    public LinkSessionResponse createLinkSession(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
//                                                 @PathVariable String connectionId) {
//        User user = currentUserService.resolve(jwt);
//        return integrationService.createLinkSession(user, workspaceId, connectionId);
//    }

//    @PostMapping("/{connectionId}/link-session/complete")
//    public IntegrationConnectionResponse completeLinkSession(@AuthenticationPrincipal Jwt jwt,
//                                                             @PathVariable String workspaceId,
//                                                             @PathVariable String connectionId,
//                                                             @Valid @RequestBody CompleteLinkSessionRequest request) {
//        User user = currentUserService.resolve(jwt);
//        return integrationService.completeLinkSession(user, workspaceId, connectionId, request);
//    }

    @PostMapping("/{connectionId}/disconnect")
    public IntegrationConnectionResponse disconnect(@AuthenticationPrincipal Jwt jwt, @PathVariable String workspaceId,
                                                    @PathVariable String connectionId) {
        User user = currentUserService.resolve(jwt);
        return integrationService.disconnect(user, workspaceId, connectionId);
    }
}
