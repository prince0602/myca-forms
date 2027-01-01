package com.mynx.myca500.patient_forms.controller;

import com.mynx.myca500.patient_forms.admin.IntegrationAdminService;
import com.mynx.myca500.patient_forms.config.SecurityConfig;
import com.mynx.myca500.patient_forms.dto.request.AdminAttachAccessTokenRequest;
import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.enums.IntegrationStatus;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.exception.BusinessExceptionHandler;
import com.mynx.myca500.patient_forms.exception.RequestValidationExceptionHandler;
import com.mynx.myca500.patient_forms.integration.AccessTokenCipher;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import com.mynx.myca500.patient_forms.service.CurrentUserService;
import com.mynx.myca500.patient_forms.service.IntegrationConnectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SuppressWarnings("unchecked")
@WebMvcTest(controllers = IntegrationAdminController.class)
@TestPropertySource(properties =
        "integrations.token-encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@ContextConfiguration(classes = {IntegrationAdminController.class, IntegrationAdminService.class,
        AccessTokenCipher.class, SecurityConfig.class, BusinessExceptionHandler.class,
        RequestValidationExceptionHandler.class, IntegrationAdminControllerTest.Config.class})
class IntegrationAdminControllerTest {

    static final String BODY = "{\"accessToken\":\" acc-123 \",\"reason\":\"OPS-9\"}";

    @TestConfiguration
    static class Config {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-31T10:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        CorsConfigurationSource corsConfigurationSource() {
            return new UrlBasedCorsConfigurationSource();
        }
    }

    @Autowired MockMvc mvc;
    @Autowired AccessTokenCipher cipher;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean CurrentUserService currentUserService;
    @MockBean WorkspaceRepository workspaces;
    @MockBean IntegrationConnectionService connections;

    Workspace ws = new Workspace();
    User admin = new User();
    IntegrationConnection connection = new IntegrationConnection();

    @BeforeEach
    void setUp() {
        ws.setId(UUID.randomUUID());
        ws.setPublicId("K7M2QX");
        ws.setPlan(Plan.PRO);
        admin.setId(UUID.randomUUID());
        admin.setEmail("ops@example.com");
        connection.setId(UUID.randomUUID());
        connection.setProduct(IntegrationProduct.ECLINICALWORKS);
        connection.setStatus(IntegrationStatus.SUBMITTED);
        when(jwtDecoder.decode("admin")).thenReturn(token("forms_admin"));
        when(jwtDecoder.decode("user")).thenReturn(token("user"));
        when(currentUserService.resolve(any())).thenReturn(admin);
        when(workspaces.findByPublicId("K7M2QX")).thenReturn(Optional.of(ws));
        when(connections.current(ws.getId())).thenReturn(Optional.of(connection));
        when(connections.storeLogin(any(), anyString(), any(), anyString(), anyMap())).thenAnswer(inv -> {
            connection.setStatus(IntegrationStatus.LOGIN_ENTERED);
            return connection;
        });
    }

    @Test
    void storesTheTokenEncryptedAndNeverReturnsOrAuditsIt() throws Exception {
        send("K7M2QX", "admin", BODY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(connection.getId().toString()))
                .andExpect(jsonPath("$.status").value("LOGIN_ENTERED"))
                .andExpect(content().string(not(containsString("acc-123"))));

        ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.forClass(Map.class);
        verify(connections).storeLogin(eq(connection.getId()), stored.capture(), eq(admin.getId()), eq("K7M2QX"),
                details.capture());
        assertThat(cipher.decrypt(stored.getValue())).isEqualTo("acc-123");
        assertThat(details.getValue()).containsEntry("source", "admin-api").containsEntry("reason", "OPS-9")
                .containsEntry("operatorEmail", "ops@example.com").doesNotContainKeys("osUser", "host");
        assertThat(details.getValue().toString()).doesNotContain("acc-123");
    }

    @Test
    void requestDoesNotPrintTheToken() {
        assertThat(new AdminAttachAccessTokenRequest("acc-123", "r").toString()).doesNotContain("acc-123");
    }

    @Test
    void requiresTheAdminRole() throws Exception {
        send("K7M2QX", "user", BODY).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/workspaces/K7M2QX/integration/access-token"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(workspaces, connections);
    }

    @Test
    void validatesInput() throws Exception {
        send("K7M2QX", "admin", "{\"accessToken\":\" \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$[0].fieldErrors.accessToken").exists())
                .andExpect(jsonPath("$[0].fieldErrors.reason").exists());
    }

    @Test
    void rejectsWorkspacesThatCannotBeConnected() throws Exception {
        expectError("NOPE22", 404, "WORKSPACE_NOT_FOUND");
        when(connections.current(ws.getId())).thenReturn(Optional.empty());
        expectError("K7M2QX", 404, "INTEGRATION_NOT_FOUND");
        ws.setPlan(Plan.PLUS);
        expectError("K7M2QX", 403, "INTEGRATIONS_NOT_ON_PLAN");
        verify(connections, never()).storeLogin(any(), any(), any(), any(), anyMap());
    }

    private void expectError(String workspaceId, int httpStatus, String errorCode) throws Exception {
        send(workspaceId, "admin", BODY).andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$[0].errorCode").value(errorCode));
    }

    private ResultActions send(String workspaceId, String token, String body) throws Exception {
        return mvc.perform(put("/api/admin/workspaces/" + workspaceId + "/integration/access-token")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static Jwt token(String role) {
        return Jwt.withTokenValue("t").header("alg", "none").subject(UUID.randomUUID().toString())
                .claim("realm_access", Map.of("roles", List.of(role))).build();
    }
}
