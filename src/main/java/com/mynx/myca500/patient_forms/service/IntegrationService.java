package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.request.ActivateIntegrationRequest;
//import com.mynx.myca500.patient_forms.dto.request.CompleteLinkSessionRequest;
import com.mynx.myca500.patient_forms.dto.response.IntegrationConnectionResponse;
import com.mynx.myca500.patient_forms.dto.response.IntegrationsResponse;
//import com.mynx.myca500.patient_forms.dto.response.LinkSessionResponse;
import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.enums.IntegrationCategory;
import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.enums.LoginEntryMode;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.integration.AccessTokenCipher;
import com.mynx.myca500.patient_forms.integration.IntegrationProvider;
import com.mynx.myca500.patient_forms.integration.IntegrationProviderException;
//import com.mynx.myca500.patient_forms.integration.LinkSessionRequest;
import com.mynx.myca500.patient_forms.integration.PatientQuery;
import com.mynx.myca500.patient_forms.integration.ProviderPatientPage;
import com.mynx.myca500.patient_forms.model.WorkspaceAccess;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;


@Slf4j
@Service
@RequiredArgsConstructor
public class IntegrationService {

    private final WorkspaceAccessService workspaceAccessService;
    private final IntegrationConnectionService connectionService;
    private final BaaService baaService;
    private final ObjectProvider<IntegrationProvider> provider;
    private final ObjectProvider<AccessTokenCipher> cipher;

    public IntegrationsResponse overview(User user, String publicWorkspaceId) {
        WorkspaceAccess access = workspaceAccessService.requireMember(user.getId(), publicWorkspaceId);
        Workspace workspace = access.workspace();
        IntegrationConnectionResponse connection = connectionService.current(workspace.getId())
                .map(IntegrationConnectionResponse::from).orElse(null);
        return new IntegrationsResponse(!workspace.getPlan().allowsIntegrations(), isConfigured(), access.isOwner(),
                catalogue(), connection);
    }

    public IntegrationConnectionResponse activate(User owner, String publicWorkspaceId,
                                                  ActivateIntegrationRequest request) {
        Workspace workspace = requireManageable(owner, publicWorkspaceId);
        requireConfigured();
        if (!request.product().isAvailable()) {
            throw new BusinessException(ErrorCode.INTEGRATION_PRODUCT_NOT_AVAILABLE);
        }
        if (request.loginEntryMode() == LoginEntryMode.EMAIL_COLLEAGUE) {
            throw new BusinessException(ErrorCode.INTEGRATION_LOGIN_MODE_NOT_AVAILABLE);
        }
        baaService.requireCurrent(request.baaVersion());
        IntegrationConnection connection = connectionService.create(workspace.getId(), workspace.getPublicId(),
                owner.getId(), request);
        return IntegrationConnectionResponse.from(connection);
    }

//    public LinkSessionResponse createLinkSession(User owner, String publicWorkspaceId, String connectionId) {
//        Workspace workspace = requireManageable(owner, publicWorkspaceId);
//        IntegrationProvider p = requireProvider();
//        AccessTokenCipher c = requireCipher();
//        IntegrationConnection connection = connectionService.requireOpen(workspace.getId(), connectionId);
//        String ref = connection.getId().toString();
//        String existingToken = connection.getAccessTokenEncrypted() == null
//                ? null : c.decrypt(connection.getAccessTokenEncrypted());
//        try {
//            String token = p.createLinkSession(new LinkSessionRequest(ref, ref, connection.getProduct(),
//                    connection.getEmrInstanceDomain(), existingToken));
//            return new LinkSessionResponse(token);
//        } catch (IntegrationProviderException e) {
//            throw linkFailure(e, "create link session", connection);
//        }
//    }

//    public IntegrationConnectionResponse completeLinkSession(User owner, String publicWorkspaceId,
//                                                             String connectionId, CompleteLinkSessionRequest request) {
//        Workspace workspace = requireManageable(owner, publicWorkspaceId);
//        IntegrationProvider p = requireProvider();
//        AccessTokenCipher c = requireCipher();
//        IntegrationConnection connection = connectionService.requireOpen(workspace.getId(), connectionId);
//        String accessToken;
//        try {
//            accessToken = p.exchangeLinkToken(request.publicToken().trim());
//        } catch (IntegrationProviderException e) {
//            throw linkFailure(e, "exchange link token", connection);
//        }
//        IntegrationConnection updated = connectionService.storeLogin(connection.getId(), c.encrypt(accessToken),
//                owner.getId(), workspace.getPublicId());
//        return IntegrationConnectionResponse.from(updated);
//    }

    public IntegrationConnectionResponse disconnect(User owner, String publicWorkspaceId, String connectionId) {
        WorkspaceAccess access = workspaceAccessService.requireOwner(owner.getId(), publicWorkspaceId);
        Workspace workspace = access.workspace();
        IntegrationConnection connection = connectionService.requireOpen(workspace.getId(), connectionId);
        return IntegrationConnectionResponse.from(
                connectionService.disconnect(connection.getId(), owner.getId(), workspace.getPublicId()));
    }
    public EmrAccess emrAccess(Workspace workspace) {
        if (!workspace.getPlan().allowsIntegrations()) {
            return EmrAccess.blocked(ErrorCode.INTEGRATIONS_NOT_ON_PLAN);
        }
        if (!isConfigured()) {
            return EmrAccess.blocked(ErrorCode.INTEGRATIONS_NOT_CONFIGURED);
        }
        IntegrationConnection connection = connectionService.current(workspace.getId()).orElse(null);
        if (connection == null) {
            return EmrAccess.blocked(ErrorCode.INTEGRATION_NOT_CONNECTED);
        }
        if (!hasOwnToken(connection)) {
            return sharedAccessToken().isPresent()
                    ? new EmrAccess(connection, null) : EmrAccess.blocked(ErrorCode.INTEGRATION_NOT_CONNECTED);
        }
        if (connection.isNeedsAttention()) {
            return EmrAccess.blocked(ErrorCode.INTEGRATION_NEEDS_ATTENTION);
        }
        return new EmrAccess(connection, null);
    }


    public ProviderPatientPage searchPatients(IntegrationConnection connection, PatientQuery query) {
        log.info("EMR patient search requested for connection {} (workspace {}, product {})",
                connection.getId(), connection.getWorkspaceId(), connection.getProduct());
        boolean ownToken = hasOwnToken(connection);
        String accessToken = ownToken
                ? requireCipher().decrypt(connection.getAccessTokenEncrypted())
                : sharedAccessToken().orElseThrow(() -> new BusinessException(ErrorCode.INTEGRATION_NOT_CONNECTED));
        ProviderPatientPage page;
        try {
            page = requireProvider().searchPatients(accessToken, query);
        } catch (IntegrationProviderException e) {
            if (e.getReason() == IntegrationProviderException.Reason.UNAUTHORIZED && !ownToken) {
                log.error("The shared EMR access token was rejected; check integrations.cobalt.access-token");
                throw new BusinessException(ErrorCode.INTEGRATION_UNAVAILABLE);
            }
            if (e.getReason() == IntegrationProviderException.Reason.UNAUTHORIZED) {
                log.warn("Connection {} access token rejected; marking it as needing attention", connection.getId());
                connectionService.markNeedsAttention(connection.getId());
                throw new BusinessException(ErrorCode.INTEGRATION_NEEDS_ATTENTION);
            }
            log.warn("Patient search failed for connection {}: {}", connection.getId(), e.getReason());
            throw new BusinessException(ErrorCode.INTEGRATION_UNAVAILABLE);
        }
        log.info("EMR patient search for connection {} returned {} patients (total {}), degraded={}",
                connection.getId(), page.patients().size(), page.totalCount(), page.accessDegraded());
        if (page.accessDegraded() && !ownToken) {
            log.error("The shared EMR access token has lost EMR access; the account must be linked again");
        } else if (page.accessDegraded()) {
            connectionService.markNeedsAttention(connection.getId());
        } else {
            connectionService.recordReadSucceeded(connection.getId());
        }
        return page;
    }

    public record EmrAccess(IntegrationConnection connection, ErrorCode blocker) {
        static EmrAccess blocked(ErrorCode blocker) {
            return new EmrAccess(null, blocker);
        }

        public boolean usable() {
            return blocker == null;
        }
    }

    private Workspace requireManageable(User owner, String publicWorkspaceId) {
        Workspace workspace = workspaceAccessService.requireOwner(owner.getId(), publicWorkspaceId).workspace();
        if (!workspace.getPlan().allowsIntegrations()) {
            throw new BusinessException(ErrorCode.INTEGRATIONS_NOT_ON_PLAN);
        }
        return workspace;
    }

    // Cobalt link flow disabled for now: access tokens are attached by an operator with the
    // usage-admin 'import-integration-token' command. Uncomment to restore in-app linking.
//    private BusinessException linkFailure(IntegrationProviderException e, String operation,
//                                          IntegrationConnection connection) {
//        log.warn("Could not {} for connection {}: {}", operation, connection.getId(), e.getReason());
//        return switch (e.getReason()) {
//            case REJECTED -> new BusinessException(ErrorCode.INTEGRATION_LINK_FAILED);
//            case UNAUTHORIZED, UNAVAILABLE -> new BusinessException(ErrorCode.INTEGRATION_UNAVAILABLE);
//        };
//    }

    private boolean isConfigured() {
        return provider.getIfAvailable() != null
                && (cipher.getIfAvailable() != null || sharedAccessToken().isPresent());
    }

    private static boolean hasOwnToken(IntegrationConnection connection) {
        return connection.getAccessTokenEncrypted() != null;
    }

    private Optional<String> sharedAccessToken() {
        IntegrationProvider p = provider.getIfAvailable();
        return p == null ? Optional.empty() : p.sharedAccessToken();
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new BusinessException(ErrorCode.INTEGRATIONS_NOT_CONFIGURED);
        }
    }

    private IntegrationProvider requireProvider() {
        IntegrationProvider p = provider.getIfAvailable();
        if (p == null) {
            throw new BusinessException(ErrorCode.INTEGRATIONS_NOT_CONFIGURED);
        }
        return p;
    }

    private AccessTokenCipher requireCipher() {
        AccessTokenCipher c = cipher.getIfAvailable();
        if (c == null) {
            throw new BusinessException(ErrorCode.INTEGRATIONS_NOT_CONFIGURED);
        }
        return c;
    }

    private static List<IntegrationsResponse.Category> catalogue() {
        return Arrays.stream(IntegrationCategory.values())
                .map(category -> new IntegrationsResponse.Category(category, Arrays.stream(IntegrationProduct.values())
                        .filter(p -> p.category() == category && p.isAvailable())
                        .map(p -> new IntegrationsResponse.Product(p, p.displayName()))
                        .toList()))
                .toList();
    }
}
