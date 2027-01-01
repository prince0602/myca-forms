package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.entity.PlanLimit;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.entity.WorkspaceBonus;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.model.UsageSnapshot;
import com.mynx.myca500.patient_forms.repository.PlanLimitRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceBonusRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FormUsageServiceTest {

    static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");

    WorkspaceRepository workspaces = mock(WorkspaceRepository.class);
    PlanLimitRepository planLimits = mock(PlanLimitRepository.class);
    WorkspaceBonusRepository bonuses = mock(WorkspaceBonusRepository.class);
    FormUsageService service = new FormUsageService(workspaces, planLimits, bonuses, Clock.fixed(NOW, ZoneOffset.UTC));

    Workspace ws;

    @BeforeEach
    void setUp() {
        ws = new Workspace();
        ws.setId(UUID.randomUUID());
        ws.setPublicId("K7M2QX");
        ws.setPlan(Plan.FREE);
        ws.setBillingAnchorAt(Instant.parse("2026-11-10T00:00:00Z"));
        ws.setUsageRefreshAt(Instant.parse("2026-12-10T00:00:00Z"));
        when(workspaces.lockById(ws.getId())).thenReturn(Optional.of(ws));
        when(planLimits.findById(Plan.FREE)).thenReturn(Optional.of(limit(Plan.FREE, 20)));
        when(planLimits.findById(Plan.PLUS)).thenReturn(Optional.of(limit(Plan.PLUS, 400)));
    }

    @Test
    void usesMonthlyAllowanceFirst() {
        ws.setFormsUsed(5);
        service.consumeOne(ws.getId());
        assertThat(ws.getFormsUsed()).isEqualTo(6);
        verify(bonuses, never()).findAvailable(any(), any());
    }

    @Test
    void fallsBackToOldestBonusWhenAllowanceUsed() {
        ws.setFormsUsed(20);
        WorkspaceBonus bonus = bonus(50, 10);
        when(bonuses.findAvailable(eq(ws.getId()), any())).thenReturn(List.of(bonus));

        service.consumeOne(ws.getId());

        assertThat(ws.getFormsUsed()).isEqualTo(20);
        assertThat(bonus.getFormsUsed()).isEqualTo(11);
    }

    @Test
    void blocksWhenAllowanceAndBonusAreExhausted() {
        ws.setFormsUsed(20);
        when(bonuses.findAvailable(eq(ws.getId()), any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.consumeOne(ws.getId()))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.FORM_LIMIT_REACHED);
        assertThat(ws.getFormsUsed()).isEqualTo(20);
    }

    @Test
    void customLimitReplacesPlanDefault() {
        ws.setFormsUsed(20);
        ws.setCustomMonthlyLimit(420);
        service.consumeOne(ws.getId());
        assertThat(ws.getFormsUsed()).isEqualTo(21);
    }

    @Test
    void limitLoweredBelowUsageUsesBonusThenBlocks() {
        // LM8: nothing is revoked; usage stays above the new limit and sends draw on bonus.
        ws.setPlan(Plan.PLUS);
        ws.setFormsUsed(300);
        ws.setCustomMonthlyLimit(100);
        WorkspaceBonus bonus = bonus(1, 0);
        when(bonuses.findAvailable(eq(ws.getId()), any())).thenReturn(List.of(bonus)).thenReturn(List.of());

        service.consumeOne(ws.getId());
        assertThat(bonus.getFormsUsed()).isEqualTo(1);
        assertThat(ws.getFormsUsed()).isEqualTo(300);
        assertThatThrownBy(() -> service.consumeOne(ws.getId())).isInstanceOf(BusinessException.class);
    }

    @Test
    void rollsOverOnBillingDateBeforeCounting() {
        ws.setFormsUsed(20);
        ws.setUsageRefreshAt(Instant.parse("2026-11-10T00:00:00Z"));

        service.consumeOne(ws.getId());

        assertThat(ws.getFormsUsed()).isEqualTo(1);
        assertThat(ws.getUsageRefreshAt()).isEqualTo("2026-12-10T00:00:00Z");
    }

    @Test
    void snapshotReportsResetUsageWithoutWriting() {
        ws.setFormsUsed(18);
        ws.setUsageRefreshAt(Instant.parse("2026-11-10T00:00:00Z"));
        when(bonuses.sumRemaining(ws.getId())).thenReturn(50L);

        UsageSnapshot snapshot = service.snapshot(ws);

        assertThat(snapshot.formsUsed()).isZero();
        assertThat(snapshot.refreshAt()).isEqualTo("2026-12-10T00:00:00Z");
        assertThat(snapshot.bonusFormsRemaining()).isEqualTo(50);
        assertThat(ws.getFormsUsed()).isEqualTo(18);
    }

    @Test
    void snapshotBlockedOnlyWhenNoBonusLeft() {
        ws.setFormsUsed(20);
        when(bonuses.sumRemaining(ws.getId())).thenReturn(0L);
        assertThat(service.snapshot(ws).sendingBlocked()).isTrue();

        when(bonuses.sumRemaining(ws.getId())).thenReturn(3L);
        assertThat(service.snapshot(ws).sendingBlocked()).isFalse();
    }

    private WorkspaceBonus bonus(int amount, int used) {
        WorkspaceBonus b = new WorkspaceBonus();
        b.setId(UUID.randomUUID());
        b.setWorkspaceId(ws.getId());
        b.setAmount(amount);
        b.setFormsUsed(used);
        return b;
    }

    static PlanLimit limit(Plan plan, int value) {
        PlanLimit l = new PlanLimit();
        l.setPlan(plan);
        l.setMonthlyLimit(value);
        return l;
    }
}
