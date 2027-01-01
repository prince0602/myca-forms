package com.mynx.myca500.patient_forms.admin;

import com.mynx.myca500.patient_forms.dto.request.AdminAttachAccessTokenRequest;
import com.mynx.myca500.patient_forms.dto.response.IntegrationConnectionResponse;
import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.integration.AccessTokenCipher;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import com.mynx.myca500.patient_forms.service.IntegrationConnectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Clock;

/**
 * Operator tooling for EMR integrations. Attaches an access token that was obtained outside the in-app link
 * flow (for example, an account already linked in the provider's dashboard) to a workspace's open connection.
 */
@Service
@RequiredArgsConstructor
public class IntegrationAdminService {

    private final WorkspaceRepository workspaceRepository;
    private final IntegrationConnectionService connectionService;
    private final ObjectProvider<AccessTokenCipher> cipher;
    private final Clock clock;

    public String importAccessToken(String publicWorkspaceId, String accessToken, AdminOperator operator) {
        if (!StringUtils.hasText(accessToken)) {
            throw new IllegalArgumentException("environment variable "
                    + UsageAdminCommandRunner.ACCESS_TOKEN_ENV + " must hold the access token");
        }
        AccessTokenCipher c = cipher.getIfAvailable();
        if (c == null) {
            throw new IllegalStateException("integrations.token-encryption-key is not configured");
        }
        Workspace ws = workspaceRepository.findByPublicId(publicWorkspaceId)
                .orElseThrow(() -> new IllegalArgumentException("No workspace " + publicWorkspaceId));
        if (!ws.getPlan().allowsIntegrations()) {
            throw new IllegalArgumentException("Workspace " + publicWorkspaceId + " is on plan " + ws.getPlan()
                    + ", which does not allow integrations");
        }
        IntegrationConnection connection = connectionService.current(ws.getId())
                .orElseThrow(() -> new IllegalArgumentException("Workspace " + publicWorkspaceId
                        + " has no open integration connection; activate the integration in the app first"));

        IntegrationConnection updated = store(ws, connection, c, accessToken, operator);
        return "Access token stored for connection " + updated.getId() + " (" + updated.getProduct()
                + ") in workspace " + ws.getPublicId() + "; status=" + updated.getStatus();
    }

    public IntegrationConnectionResponse attachAccessToken(User admin, String publicWorkspaceId,
                                                           AdminAttachAccessTokenRequest request) {
        AccessTokenCipher c = cipher.getIfAvailable();
        if (c == null) {
            throw new BusinessException(ErrorCode.INTEGRATIONS_NOT_CONFIGURED);
        }
        Workspace ws = workspaceRepository.findByPublicId(publicWorkspaceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.WORKSPACE_NOT_FOUND));
        if (!ws.getPlan().allowsIntegrations()) {
            throw new BusinessException(ErrorCode.INTEGRATIONS_NOT_ON_PLAN);
        }
        IntegrationConnection connection = connectionService.current(ws.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INTEGRATION_NOT_FOUND));
        return IntegrationConnectionResponse.from(store(ws, connection, c, request.accessToken(),
                AdminOperator.api(admin.getId(), admin.getEmail(), request.reason())));
    }

    private IntegrationConnection store(Workspace ws, IntegrationConnection connection, AccessTokenCipher c,
                                        String accessToken, AdminOperator operator) {
        return connectionService.storeLogin(connection.getId(), c.encrypt(accessToken.trim()), operator.userId(),
                ws.getPublicId(), operator.auditDetails(clock.instant()));
    }
}
