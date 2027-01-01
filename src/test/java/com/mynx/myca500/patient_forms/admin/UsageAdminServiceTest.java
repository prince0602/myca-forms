package com.mynx.myca500.patient_forms.admin;

import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.entity.WorkspaceBonus;
import com.mynx.myca500.patient_forms.enums.AuditAction;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.repository.PlanLimitRepository;
import com.mynx.myca500.patient_forms.repository.UserRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceBonusRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import com.mynx.myca500.patient_forms.service.AuditService;
import com.mynx.myca500.patient_forms.service.FormUsageService;
import com.mynx.myca500.patient_forms.service.PlanChangeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class UsageAdminServiceTest {

    static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");

    WorkspaceRepository workspaces = mock(WorkspaceRepository.class);
    WorkspaceBonusRepository bonuses = mock(WorkspaceBonusRepository.class);
    UserRepository users = mock(UserRepository.class);
    FormUsageService usage = mock(FormUsageService.class);
    AuditService audit = mock(AuditService.class);
    UsageAdminService service = new UsageAdminService(workspaces, mock(PlanLimitRepository.class), bonuses, users,
            usage, mock(PlanChangeService.class), audit, Clock.fixed(NOW, ZoneOffset.UTC));

    Workspace ws = new Workspace();
    AdminOperator operator = new AdminOperator(UUID.randomUUID(), "ops@example.com", "deploy", "bastion", "OPS-123 goodwill");

    @BeforeEach
    void setUp() {
        ws.setId(UUID.randomUUID());
        ws.setPublicId("K7M2QX");
        ws.setPlan(Plan.PLUS);
        when(workspaces.findByPublicId("K7M2QX")).thenReturn(Optional.of(ws));
        when(usage.lock(ws.getId())).thenReturn(ws);
    }

    @Test
    void reasonIsRequired() {
        assertThatThrownBy(() -> service.resolveOperator("ops@example.com", "  ", "u", "h"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--reason");
    }

    @Test
    void operatorMustBeAKnownUser() {
        when(users.findByEmail("ghost@example.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.resolveOperator("ghost@example.com", "why", "u", "h"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void resolvesOperator() {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setEmail("ops@example.com");
        when(users.findByEmail("ops@example.com")).thenReturn(Optional.of(u));
        AdminOperator op = service.resolveOperator("OPS@example.com", " why ", "deploy", "bastion");
        assertThat(op.userId()).isEqualTo(u.getId());
        assertThat(op.reason()).isEqualTo("why");
    }

    @Test
    void customLimitIsAuditedWithOldAndNewValues() {
        ws.setCustomMonthlyLimit(null);

        service.setCustomLimit("K7M2QX", 420, operator);

        assertThat(ws.getCustomMonthlyLimit()).isEqualTo(420);
        Map<String, Object> details = captureAudit(AuditAction.CUSTOM_LIMIT_SET);
        assertThat(details).containsEntry("oldValue", "null").containsEntry("newValue", 420)
                .containsEntry("reason", "OPS-123 goodwill").containsEntry("osUser", "deploy");
    }

    @Test
    void negativeLimitIsRejected() {
        assertThatThrownBy(() -> service.setCustomLimit("K7M2QX", -1, operator))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void bonusRecordsReasonAndGrantor() {
        when(bonuses.sumRemaining(ws.getId())).thenReturn(10L);
        when(bonuses.save(any())).thenAnswer(inv -> {
            WorkspaceBonus b = inv.getArgument(0);
            b.setId(UUID.randomUUID());
            return b;
        });

        service.grantBonus("K7M2QX", 50, operator);

        ArgumentCaptor<WorkspaceBonus> saved = ArgumentCaptor.forClass(WorkspaceBonus.class);
        verify(bonuses).save(saved.capture());
        assertThat(saved.getValue().getAmount()).isEqualTo(50);
        assertThat(saved.getValue().getReason()).isEqualTo("OPS-123 goodwill");
        assertThat(saved.getValue().getGrantedBy()).isEqualTo(operator.userId());
        assertThat(captureAudit(AuditAction.BONUS_GRANTED)).containsEntry("oldValue", 10L).containsEntry("newValue", 60L);
    }

    @Test
    void bonusMustBePositive() {
        assertThatThrownBy(() -> service.grantBonus("K7M2QX", 0, operator)).isInstanceOf(IllegalArgumentException.class);
    }

    private Map<String, Object> captureAudit(AuditAction action) {
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.forClass(Map.class);
        verify(audit).record(eq(action), eq(operator.userId()), eq(ws.getId()), eq("K7M2QX"), details.capture());
        return details.getValue();
    }
}
