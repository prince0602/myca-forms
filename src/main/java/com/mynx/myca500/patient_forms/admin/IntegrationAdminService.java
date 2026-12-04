package com.mynx.myca500.patient_forms.admin;

import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.integration.AccessTokenCipher;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import com.mynx.myca500.patient_forms.service.IntegrationConnectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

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

        Map<String, Object> details = new HashMap<>();
        details.put("reason", operator.reason());
        details.put("source", "usage-admin");
        details.put("operatorEmail", operator.email());
        details.put("osUser", String.valueOf(operator.osUser()));
        details.put("host", String.valueOf(operator.host()));
        details.put("at", Instant.now(clock).toString());
        IntegrationConnection updated = connectionService.storeLogin(connection.getId(),
                c.encrypt(accessToken.trim()), operator.userId(), ws.getPublicId(), details);
        return "Access token stored for connection " + updated.getId() + " (" + updated.getProduct()
                + ") in workspace " + ws.getPublicId() + "; status=" + updated.getStatus();
    }
}
