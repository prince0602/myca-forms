package com.mynx.myca500.patient_forms.controller;

import com.mynx.myca500.patient_forms.admin.UsageAdminApiService;
import com.mynx.myca500.patient_forms.admin.UsageAdminService;
import com.mynx.myca500.patient_forms.config.SecurityConfig;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.entity.WorkspaceBonus;
import com.mynx.myca500.patient_forms.enums.AuditAction;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.exception.BusinessExceptionHandler;
import com.mynx.myca500.patient_forms.exception.RequestValidationExceptionHandler;
import com.mynx.myca500.patient_forms.model.UsageSnapshot;
import com.mynx.myca500.patient_forms.repository.PlanLimitRepository;
import com.mynx.myca500.patient_forms.repository.UserRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceBonusRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import com.mynx.myca500.patient_forms.service.AuditService;
import com.mynx.myca500.patient_forms.service.CurrentUserService;
import com.mynx.myca500.patient_forms.service.FormUsageService;
import com.mynx.myca500.patient_forms.service.PlanChangeService;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real security chain and admin services; persistence, usage/plan services and token decoding are mocked. */
@SuppressWarnings("unchecked")
@WebMvcTest(controllers = UsageAdminController.class)
@ContextConfiguration(classes = {UsageAdminController.class, UsageAdminApiService.class, UsageAdminService.class,
        SecurityConfig.class, BusinessExceptionHandler.class, RequestValidationExceptionHandler.class,
        UsageAdminControllerTest.Config.class})
class UsageAdminControllerTest {

    static final Instant NOW = Instant.parse("2026-12-31T10:00:00Z");
    static final String BASE = "/api/admin/workspaces/K7M2QX";

    @TestConfiguration
    static class Config {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean
        CorsConfigurationSource corsConfigurationSource() {
            return new UrlBasedCorsConfigurationSource();
        }
    }

    @Autowired MockMvc mvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean CurrentUserService currentUserService;
    @MockBean WorkspaceRepository workspaces;
    @MockBean PlanLimitRepository planLimits;
    @MockBean WorkspaceBonusRepository bonuses;
    @MockBean UserRepository users;
    @MockBean FormUsageService usage;
    @MockBean PlanChangeService planChange;
    @MockBean AuditService audit;

    Workspace ws = new Workspace();
    User admin = new User();

    @BeforeEach
    void setUp() {
        ws.setId(UUID.randomUUID());
        ws.setPublicId("K7M2QX");
        ws.setPlan(Plan.FREE);
        admin.setId(UUID.randomUUID());
        admin.setEmail("ops@example.com");
        when(jwtDecoder.decode("admin")).thenReturn(token("forms_admin"));
        when(jwtDecoder.decode("user")).thenReturn(token("user"));
        when(currentUserService.resolve(any())).thenReturn(admin);
        when(workspaces.findByPublicId("K7M2QX")).thenReturn(Optional.of(ws));
        when(usage.lock(ws.getId())).thenReturn(ws);
        when(usage.snapshot(ws)).thenAnswer(inv -> new UsageSnapshot(ws.getPlan(), ws.getBillingInterval(),
                ws.getCustomMonthlyLimit() != null ? ws.getCustomMonthlyLimit() : 20,
                ws.getCustomMonthlyLimit() != null, 5, 0, NOW));
        when(planChange.changePlanLocked(any(), any(), any())).thenAnswer(inv -> {
            ws.setPlan(inv.getArgument(1));
            ws.setBillingInterval(inv.getArgument(2));
            return Map.of("oldPlan", "FREE");
        });
    }

    @Test
    void setsPlanAndAuditsTheSignedInAdmin() throws Exception {
        mvc.perform(json(put(BASE + "/plan"), "admin",
                        "{\"plan\":\"PRO\",\"billingInterval\":\"MONTHLY\",\"reason\":\" OPS-1 \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workspaceId").value("K7M2QX"))
                .andExpect(jsonPath("$.plan").value("PRO"))
                .andExpect(jsonPath("$.billingInterval").value("MONTHLY"));

        assertThat(captureAudit(AuditAction.PLAN_CHANGED)).containsEntry("source", "admin-api")
                .containsEntry("reason", "OPS-1").containsEntry("operatorEmail", "ops@example.com")
                .doesNotContainKeys("osUser", "host");
    }

    @Test
    void freePlanDropsTheInterval() throws Exception {
        ws.setPlan(Plan.PLUS);
        mvc.perform(json(put(BASE + "/plan"), "admin",
                "{\"plan\":\"FREE\",\"billingInterval\":\"ANNUAL\",\"reason\":\"r\"}")).andExpect(status().isOk());
        verify(planChange).changePlanLocked(ws, Plan.FREE, null);
    }

    @Test
    void samePlanIsAConflict() throws Exception {
        mvc.perform(json(put(BASE + "/plan"), "admin", "{\"plan\":\"FREE\",\"reason\":\"r\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$[0].errorCode").value("ALREADY_ON_PLAN"));
        verifyNoInteractions(planChange, audit);
    }

    @Test
    void setsAndRemovesCustomLimit() throws Exception {
        mvc.perform(json(put(BASE + "/custom-limit"), "admin", "{\"monthlyLimit\":420,\"reason\":\"deal\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyLimit").value(420))
                .andExpect(jsonPath("$.customLimit").value(true));
        mvc.perform(auth(delete(BASE + "/custom-limit").param("reason", "ended"), "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customLimit").value(false));
        assertThat(captureAudit(AuditAction.CUSTOM_LIMIT_REMOVED)).containsEntry("reason", "ended");
    }

    @Test
    void grantsBonus() throws Exception {
        when(bonuses.save(any())).thenAnswer(inv -> {
            WorkspaceBonus b = inv.getArgument(0);
            b.setId(UUID.randomUUID());
            return b;
        });
        mvc.perform(json(post(BASE + "/bonuses"), "admin", "{\"amount\":50,\"reason\":\"goodwill\"}"))
                .andExpect(status().isOk());
        ArgumentCaptor<WorkspaceBonus> saved = ArgumentCaptor.forClass(WorkspaceBonus.class);
        verify(bonuses).save(saved.capture());
        assertThat(saved.getValue().getAmount()).isEqualTo(50);
        assertThat(saved.getValue().getGrantedBy()).isEqualTo(admin.getId());
    }

    @Test
    void usersWithoutTheRoleAreRejectedOnEveryEndpoint() throws Exception {
        mvc.perform(json(put(BASE + "/plan"), "user", "{\"plan\":\"PRO\",\"reason\":\"r\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(json(put(BASE + "/custom-limit"), "user", "{\"monthlyLimit\":9,\"reason\":\"r\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(auth(delete(BASE + "/custom-limit").param("reason", "r"), "user"))
                .andExpect(status().isForbidden());
        mvc.perform(json(post(BASE + "/bonuses"), "user", "{\"amount\":9,\"reason\":\"r\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(workspaces, audit, currentUserService);
    }

    @Test
    void missingTokenIsUnauthorized() throws Exception {
        mvc.perform(post(BASE + "/bonuses")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidInputReturnsFieldErrors() throws Exception {
        mvc.perform(json(put(BASE + "/custom-limit"), "admin", "{\"monthlyLimit\":-1,\"reason\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$[0].errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$[0].fieldErrors.monthlyLimit").exists())
                .andExpect(jsonPath("$[0].fieldErrors.reason").exists());
        mvc.perform(json(post(BASE + "/bonuses"), "admin", "{\"amount\":0,\"reason\":\"r\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$[0].fieldErrors.amount").exists());
        mvc.perform(auth(delete(BASE + "/custom-limit"), "admin"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$[0].fieldErrors.reason").exists());
        mvc.perform(json(put(BASE + "/plan"), "admin", "{\"plan\":\"GOLD\",\"reason\":\"r\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$[0].errorCode").value("MALFORMED_BODY"));
    }

    @Test
    void unknownWorkspaceIsNotFound() throws Exception {
        mvc.perform(json(post("/api/admin/workspaces/NOPE22/bonuses"), "admin", "{\"amount\":5,\"reason\":\"r\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$[0].errorCode").value("WORKSPACE_NOT_FOUND"));
    }

    private Map<String, Object> captureAudit(AuditAction action) {
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.forClass(Map.class);
        verify(audit).record(eq(action), eq(admin.getId()), eq(ws.getId()), eq("K7M2QX"), details.capture());
        return details.getValue();
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String token, String body) {
        return auth(request, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private static Jwt token(String role) {
        return Jwt.withTokenValue("t").header("alg", "none").subject(UUID.randomUUID().toString())
                .claim("realm_access", Map.of("roles", List.of(role))).build();
    }
}
