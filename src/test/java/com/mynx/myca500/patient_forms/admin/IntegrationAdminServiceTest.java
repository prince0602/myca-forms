package com.mynx.myca500.patient_forms.admin;

import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.enums.IntegrationStatus;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.integration.AccessTokenCipher;
import com.mynx.myca500.patient_forms.integration.IntegrationsProperties;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import com.mynx.myca500.patient_forms.service.IntegrationConnectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class IntegrationAdminServiceTest {

    WorkspaceRepository workspaces = mock(WorkspaceRepository.class);
    IntegrationConnectionService connections = mock(IntegrationConnectionService.class);
    ObjectProvider<AccessTokenCipher> cipherRef = mock(ObjectProvider.class);
    AccessTokenCipher cipher = new AccessTokenCipher(
            new IntegrationsProperties(Base64.getEncoder().encodeToString(new byte[32])));
    IntegrationAdminService service = new IntegrationAdminService(workspaces, connections, cipherRef,
            Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC));

    AdminOperator operator = new AdminOperator(UUID.randomUUID(), "ops@example.com", "root", "box", "Existing link");
    Workspace ws = new Workspace();
    IntegrationConnection connection = new IntegrationConnection();

    @BeforeEach
    void setUp() {
        ws.setId(UUID.randomUUID());
        ws.setPublicId("K7M2QX");
        ws.setPlan(Plan.PRO);
        connection.setId(UUID.randomUUID());
        connection.setProduct(IntegrationProduct.ECLINICALWORKS);
        connection.setStatus(IntegrationStatus.SUBMITTED);
        when(workspaces.findByPublicId("K7M2QX")).thenReturn(Optional.of(ws));
        when(connections.current(ws.getId())).thenReturn(Optional.of(connection));
        when(cipherRef.getIfAvailable()).thenReturn(cipher);
    }

    @Test
    void storesEncryptedTokenWithAuditReason() {
        when(connections.storeLogin(eq(connection.getId()), anyString(), eq(operator.userId()), eq("K7M2QX"), anyMap()))
                .thenAnswer(inv -> {
                    connection.setStatus(IntegrationStatus.LOGIN_ENTERED);
                    return connection;
                });

        String result = service.importAccessToken("K7M2QX", "  acc-123 \n", operator);

        ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.forClass(Map.class);
        verify(connections).storeLogin(eq(connection.getId()), stored.capture(), eq(operator.userId()),
                eq("K7M2QX"), details.capture());
        assertThat(stored.getValue()).doesNotContain("acc-123");
        assertThat(cipher.decrypt(stored.getValue())).isEqualTo("acc-123");
        assertThat(details.getValue()).containsEntry("reason", "Existing link").containsEntry("source", "usage-admin");
        assertThat(result).contains("LOGIN_ENTERED").doesNotContain("acc-123");
    }

    @Test
    void missingTokenIsABadArgument() {
        assertThatThrownBy(() -> service.importAccessToken("K7M2QX", " ", operator))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(UsageAdminCommandRunner.ACCESS_TOKEN_ENV);
        verify(connections, never()).storeLogin(any(), any(), any(), any(), anyMap());
    }

    @Test
    void requiresAnOpenConnection() {
        when(connections.current(ws.getId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.importAccessToken("K7M2QX", "acc", operator))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no open integration connection");
    }

    @Test
    void requiresPlanWithIntegrations() {
        ws.setPlan(Plan.PLUS);
        assertThatThrownBy(() -> service.importAccessToken("K7M2QX", "acc", operator))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("does not allow integrations");
    }

    @Test
    void requiresEncryptionKey() {
        when(cipherRef.getIfAvailable()).thenReturn(null);
        assertThatThrownBy(() -> service.importAccessToken("K7M2QX", "acc", operator))
                .isInstanceOf(IllegalStateException.class);
    }
}
