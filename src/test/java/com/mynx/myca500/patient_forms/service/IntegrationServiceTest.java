package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.request.ActivateIntegrationRequest;
//import com.mynx.myca500.patient_forms.dto.request.CompleteLinkSessionRequest;
import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.entity.Membership;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.enums.IntegrationStatus;
import com.mynx.myca500.patient_forms.enums.LoginEntryMode;
import com.mynx.myca500.patient_forms.enums.MembershipRole;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.integration.AccessTokenCipher;
import com.mynx.myca500.patient_forms.integration.IntegrationProvider;
import com.mynx.myca500.patient_forms.integration.IntegrationProviderException;
import com.mynx.myca500.patient_forms.integration.IntegrationsProperties;
//import com.mynx.myca500.patient_forms.integration.LinkSessionRequest;
import com.mynx.myca500.patient_forms.integration.PatientQuery;
import com.mynx.myca500.patient_forms.integration.ProviderPatientPage;
import com.mynx.myca500.patient_forms.model.WorkspaceAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class IntegrationServiceTest {

    WorkspaceAccessService access = mock(WorkspaceAccessService.class);
    IntegrationConnectionService connections = mock(IntegrationConnectionService.class);
    BaaService baa = mock(BaaService.class);
    IntegrationProvider provider = mock(IntegrationProvider.class);
    AccessTokenCipher cipher = new AccessTokenCipher(
            new IntegrationsProperties(Base64.getEncoder().encodeToString(new byte[32])));
    ObjectProvider<IntegrationProvider> providerRef = mock(ObjectProvider.class);
    ObjectProvider<AccessTokenCipher> cipherRef = mock(ObjectProvider.class);
    IntegrationService service = new IntegrationService(access, connections, baa, providerRef, cipherRef);

    User owner = new User();
    Workspace ws = new Workspace();
    Membership membership = new Membership();
    IntegrationConnection connection = new IntegrationConnection();

    @BeforeEach
    void setUp() {
        owner.setId(UUID.randomUUID());
        ws.setId(UUID.randomUUID());
        ws.setPublicId("K7M2QX");
        ws.setPlan(Plan.PRO);
        membership.setRole(MembershipRole.OWNER);
        when(access.requireOwner(owner.getId(), "K7M2QX")).thenReturn(new WorkspaceAccess(ws, membership));
        when(access.requireMember(owner.getId(), "K7M2QX")).thenReturn(new WorkspaceAccess(ws, membership));
        when(providerRef.getIfAvailable()).thenReturn(provider);
        when(cipherRef.getIfAvailable()).thenReturn(cipher);
        connection.setId(UUID.randomUUID());
        connection.setWorkspaceId(ws.getId());
        connection.setProduct(IntegrationProduct.ECLINICALWORKS);
        connection.setEmrInstanceDomain("https://clinic.example.com");
        connection.setStatus(IntegrationStatus.SUBMITTED);
        when(connections.requireOpen(ws.getId(), connection.getId().toString())).thenReturn(connection);
    }

    @Test
    void activationNeedsPro() {
        ws.setPlan(Plan.PLUS);

        assertThatThrownBy(() -> service.activate(owner, "K7M2QX", request(LoginEntryMode.SELF)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTEGRATIONS_NOT_ON_PLAN));
        verify(connections, never()).create(any(), any(), any(), any());
    }

    @Test
    void activationChecksBaaVersionAndCreatesConnection() {
        when(connections.create(eq(ws.getId()), eq("K7M2QX"), eq(owner.getId()), any())).thenReturn(connection);

        assertThat(service.activate(owner, "K7M2QX", request(LoginEntryMode.SELF)).status())
                .isEqualTo(IntegrationStatus.SUBMITTED);
        verify(baa).requireCurrent("2026.2");
    }

    @Test
    void onlyAvailableProductsCanBeActivated() {
        ActivateIntegrationRequest athena = new ActivateIntegrationRequest(IntegrationProduct.ATHENAHEALTH,
                "Sunrise Clinic", "Ana Admin", "ana@example.com", "(555) 123-4567", LoginEntryMode.SELF,
                "ehr.example.com", true, true, "2026.2", true);

        assertThatThrownBy(() -> service.activate(owner, "K7M2QX", athena))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTEGRATION_PRODUCT_NOT_AVAILABLE));
        verify(connections, never()).create(any(), any(), any(), any());
    }

    @Test
    void catalogueShowsOnlyEclinicalWorks() {
        assertThat(service.overview(owner, "K7M2QX").categories()).singleElement()
                .satisfies(c -> assertThat(c.products()).extracting(p -> p.product())
                        .containsExactly(IntegrationProduct.ECLINICALWORKS));
    }

    @Test
    void colleagueLinkModeIsNotAvailableYet() {
        assertThatThrownBy(() -> service.activate(owner, "K7M2QX", request(LoginEntryMode.EMAIL_COLLEAGUE)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTEGRATION_LOGIN_MODE_NOT_AVAILABLE));
    }

    @Test
    void unconfiguredServerReturnsNotConfigured() {
        when(providerRef.getIfAvailable()).thenReturn(null);

        assertThatThrownBy(() -> service.activate(owner, "K7M2QX", request(LoginEntryMode.SELF)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTEGRATIONS_NOT_CONFIGURED));
        assertThat(service.overview(owner, "K7M2QX").available()).isFalse();
    }

    // Cobalt link flow disabled for now: access tokens are attached by an operator with the
    // usage-admin 'import-integration-token' command. Uncomment to restore in-app linking.
//    @Test
//    void linkSessionUsesConnectionIdAsReferences() {
//        when(provider.createLinkSession(any())).thenReturn("link-token");

//        assertThat(service.createLinkSession(owner, "K7M2QX", connection.getId().toString()).linkToken())
//                .isEqualTo("link-token");
//        String ref = connection.getId().toString();
//        verify(provider).createLinkSession(new LinkSessionRequest(ref, ref, IntegrationProduct.ECLINICALWORKS,
//                "https://clinic.example.com", null));
//    }

//    @Test
//    void reconnectUsesUpdateModeWithCurrentToken() {
//        connection.setStatus(IntegrationStatus.CONNECTED);
//        connection.setNeedsAttention(true);
//        connection.setAccessTokenEncrypted(cipher.encrypt("acc-old"));
//        when(provider.createLinkSession(any())).thenReturn("link-token");

//        service.createLinkSession(owner, "K7M2QX", connection.getId().toString());

//        String ref = connection.getId().toString();
//        verify(provider).createLinkSession(new LinkSessionRequest(ref, ref, IntegrationProduct.ECLINICALWORKS,
//                "https://clinic.example.com", "acc-old"));
//    }

//    @Test
//    void rejectedLinkSessionMapsToGenericError() {
//        when(provider.createLinkSession(any()))
//                .thenThrow(new IntegrationProviderException(IntegrationProviderException.Reason.REJECTED, "bad domain"));

//        assertThatThrownBy(() -> service.createLinkSession(owner, "K7M2QX", connection.getId().toString()))
//                .isInstanceOfSatisfying(BusinessException.class,
//                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTEGRATION_LINK_FAILED));
//    }

//    @Test
//    void completingLinkStoresOnlyEncryptedToken() {
//        when(provider.exchangeLinkToken("pub-1")).thenReturn("plain-access-token");
//        when(connections.storeLogin(eq(connection.getId()), anyString(), eq(owner.getId()), eq("K7M2QX")))
//                .thenReturn(connection);

//        service.completeLinkSession(owner, "K7M2QX", connection.getId().toString(),
//                new CompleteLinkSessionRequest("pub-1"));

//        ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
//        verify(connections).storeLogin(eq(connection.getId()), stored.capture(), eq(owner.getId()), eq("K7M2QX"));
//        assertThat(stored.getValue()).doesNotContain("plain-access-token");
//        assertThat(cipher.decrypt(stored.getValue())).isEqualTo("plain-access-token");
//    }

    @Test
    void emrAccessExplainsWhySearchIsUnavailable() {
        when(connections.current(ws.getId())).thenReturn(Optional.of(connection));
        assertThat(service.emrAccess(ws).blocker()).isEqualTo(ErrorCode.INTEGRATION_NOT_CONNECTED);

        connection.setStatus(IntegrationStatus.LOGIN_ENTERED);
        connection.setAccessTokenEncrypted(cipher.encrypt("t"));
        assertThat(service.emrAccess(ws).usable()).isTrue();

        connection.setNeedsAttention(true);
        assertThat(service.emrAccess(ws).blocker()).isEqualTo(ErrorCode.INTEGRATION_NEEDS_ATTENTION);

        ws.setPlan(Plan.PLUS);
        assertThat(service.emrAccess(ws).blocker()).isEqualTo(ErrorCode.INTEGRATIONS_NOT_ON_PLAN);
    }

    @Test
    void rejectedTokenMarksConnectionNeedingAttention() {
        connection.setAccessTokenEncrypted(cipher.encrypt("acc"));
        when(provider.searchPatients(eq("acc"), any()))
                .thenThrow(new IntegrationProviderException(IntegrationProviderException.Reason.UNAUTHORIZED, "401"));

        assertThatThrownBy(() -> service.searchPatients(connection, new PatientQuery("A", "B", null, 25)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTEGRATION_NEEDS_ATTENTION));
        verify(connections).markNeedsAttention(connection.getId());
    }

    @Test
    void successfulReadMarksConnectedAndDegradedReadNeedsAttention() {
        connection.setAccessTokenEncrypted(cipher.encrypt("acc"));
        when(provider.searchPatients(eq("acc"), any()))
                .thenReturn(new ProviderPatientPage(List.of(), 0, false))
                .thenReturn(new ProviderPatientPage(List.of(), 0, true));

        service.searchPatients(connection, new PatientQuery("A", "B", null, 25));
        verify(connections).recordReadSucceeded(connection.getId());

        service.searchPatients(connection, new PatientQuery("A", "B", null, 25));
        verify(connections).markNeedsAttention(connection.getId());
    }

    @Test
    void sharedTokenIsUsedAfterActivationWhenWorkspaceHasNoToken() {
        when(connections.current(ws.getId())).thenReturn(Optional.of(connection));
        when(cipherRef.getIfAvailable()).thenReturn(null);
        when(provider.sharedAccessToken()).thenReturn(Optional.of("shared"));
        when(provider.searchPatients(eq("shared"), any())).thenReturn(new ProviderPatientPage(List.of(), 0, false));

        assertThat(service.overview(owner, "K7M2QX").available()).isTrue();
        assertThat(service.emrAccess(ws).usable()).isTrue();
        service.searchPatients(connection, new PatientQuery("A", "B", null, 25));

        verify(connections).recordReadSucceeded(connection.getId());
    }

    @Test
    void sharedTokenStillNeedsProAndActivation() {
        when(provider.sharedAccessToken()).thenReturn(Optional.of("shared"));
        when(connections.current(ws.getId())).thenReturn(Optional.empty());
        assertThat(service.emrAccess(ws).blocker()).isEqualTo(ErrorCode.INTEGRATION_NOT_CONNECTED);

        ws.setPlan(Plan.PLUS);
        assertThat(service.emrAccess(ws).blocker()).isEqualTo(ErrorCode.INTEGRATIONS_NOT_ON_PLAN);
    }

    @Test
    void workspaceTokenWinsOverSharedToken() {
        connection.setStatus(IntegrationStatus.LOGIN_ENTERED);
        connection.setAccessTokenEncrypted(cipher.encrypt("own"));
        when(provider.sharedAccessToken()).thenReturn(Optional.of("shared"));
        when(provider.searchPatients(eq("own"), any())).thenReturn(new ProviderPatientPage(List.of(), 0, false));

        service.searchPatients(connection, new PatientQuery("A", "B", null, 25));

        verify(provider, never()).searchPatients(eq("shared"), any());
    }

    @Test
    void sharedTokenProblemsDoNotFlagTheWorkspaceConnection() {
        when(provider.sharedAccessToken()).thenReturn(Optional.of("shared"));
        when(provider.searchPatients(eq("shared"), any()))
                .thenReturn(new ProviderPatientPage(List.of(), 0, true))
                .thenThrow(new IntegrationProviderException(IntegrationProviderException.Reason.UNAUTHORIZED, "401"));

        service.searchPatients(connection, new PatientQuery("A", "B", null, 25));
        assertThatThrownBy(() -> service.searchPatients(connection, new PatientQuery("A", "B", null, 25)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTEGRATION_UNAVAILABLE));

        verify(connections, never()).markNeedsAttention(any());
    }

    ActivateIntegrationRequest request(LoginEntryMode mode) {
        return new ActivateIntegrationRequest(IntegrationProduct.ECLINICALWORKS, "Sunrise Clinic", "Ana Admin",
                "ana@example.com", "(555) 123-4567", mode, "https://clinic.example.com", true, true, "2026.2", true);
    }
}
