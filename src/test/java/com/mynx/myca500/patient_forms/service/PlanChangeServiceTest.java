package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.enums.AuditAction;
import com.mynx.myca500.patient_forms.enums.BillingInterval;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.payment.VerifiedPayment;
import com.mynx.myca500.patient_forms.repository.PlanLimitRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceBonusRepository;
import com.mynx.myca500.patient_forms.repository.WorkspacePaymentRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlanChangeServiceTest {

    static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");
    Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    WorkspaceRepository workspaces = mock(WorkspaceRepository.class);
    WorkspaceBonusRepository bonuses = mock(WorkspaceBonusRepository.class);
    WorkspacePaymentRepository payments = mock(WorkspacePaymentRepository.class);
    AuditService audit = mock(AuditService.class);
    FormUsageService usage = new FormUsageService(workspaces, mock(PlanLimitRepository.class), bonuses, clock);
    IntegrationConnectionService integrations = mock(IntegrationConnectionService.class);
    PlanChangeService service = new PlanChangeService(usage, payments, audit, integrations, clock);

    Workspace ws = new Workspace();
    UUID owner = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ws.setId(UUID.randomUUID());
        ws.setPublicId("K7M2QX");
        ws.setPlan(Plan.FREE);
        ws.setFormsUsed(20);
        ws.setBillingAnchorAt(Instant.parse("2026-11-10T00:00:00Z"));
        ws.setUsageRefreshAt(Instant.parse("2026-12-10T00:00:00Z"));
        when(workspaces.lockById(ws.getId())).thenReturn(Optional.of(ws));
    }

    @Test
    void paidUpgradeIsImmediateAndStartsNewCycle() {
        service.applyPaidUpgrade(ws.getId(), Plan.PLUS, BillingInterval.ANNUAL,
                new VerifiedPayment("pi_1", 118_800, "USD"), owner);

        assertThat(ws.getPlan()).isEqualTo(Plan.PLUS);
        assertThat(ws.getBillingInterval()).isEqualTo(BillingInterval.ANNUAL);
        assertThat(ws.getFormsUsed()).isZero();
        assertThat(ws.getBillingAnchorAt()).isEqualTo(NOW);
        assertThat(ws.getUsageRefreshAt()).isEqualTo("2026-12-27T10:00:00Z");
        assertThat(ws.getPaymentReference()).isEqualTo("pi_1");
        verify(payments).saveAndFlush(any());
        verify(audit).record(eq(AuditAction.PLAN_UPGRADED), eq(owner), eq(ws.getId()), eq("K7M2QX"), anyMap());
    }

    @Test
    void plusToProUpgradeStartsNewCycle() {
        ws.setPlan(Plan.PLUS);
        ws.setBillingInterval(BillingInterval.ANNUAL);

        service.applyPaidUpgrade(ws.getId(), Plan.PRO, BillingInterval.MONTHLY,
                new VerifiedPayment("pi_3", 33_900, "USD"), owner);

        assertThat(ws.getPlan()).isEqualTo(Plan.PRO);
        assertThat(ws.getBillingInterval()).isEqualTo(BillingInterval.MONTHLY);
        assertThat(ws.getFormsUsed()).isZero();
        assertThat(ws.getBillingAnchorAt()).isEqualTo(NOW);
    }

    @Test
    void paidUpgradeNeverDowngradesWhenHigherPlanWonTheRace() {
        ws.setPlan(Plan.PRO);

        assertThatThrownBy(() -> service.applyPaidUpgrade(ws.getId(), Plan.PLUS, BillingInterval.ANNUAL,
                new VerifiedPayment("pi_1", 118_800, "USD"), owner))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.PLAN_DOWNGRADE_NOT_SUPPORTED);
        assertThat(ws.getPlan()).isEqualTo(Plan.PRO);
        verifyNoInteractions(payments);
    }

    @Test
    void reusedPaymentReferenceIsRejected() {
        when(payments.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));
        assertThatThrownBy(() -> service.applyPaidUpgrade(ws.getId(), Plan.PLUS, BillingInterval.MONTHLY,
                new VerifiedPayment("pi_1", 12_000, "USD"), owner))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.PAYMENT_ALREADY_USED);
        assertThat(ws.getPlan()).isEqualTo(Plan.FREE);
    }

    @Test
    void downgradeRemovesCustomLimitAndLeavesBonusesAlone() {
        ws.setPlan(Plan.PLUS);
        ws.setBillingInterval(BillingInterval.MONTHLY);
        ws.setCustomMonthlyLimit(420);
        ws.setFormsUsed(150);

        service.changePlanLocked(ws, Plan.FREE, null);

        assertThat(ws.getPlan()).isEqualTo(Plan.FREE);
        assertThat(ws.getCustomMonthlyLimit()).isNull();
        assertThat(ws.getBillingInterval()).isNull();
        assertThat(ws.getFormsUsed()).isEqualTo(150); // LM8: blocked until next refresh, nothing revoked
        verifyNoInteractions(bonuses);
    }

    @Test
    void leavingProDisconnectsIntegrationImmediately() {
        ws.setPlan(Plan.PRO);

        Map<String, Object> details = service.changePlanLocked(ws, Plan.PLUS, BillingInterval.MONTHLY);

        verify(integrations).disconnectForPlanChange(ws.getId(), "K7M2QX");
        assertThat(details).containsEntry("integrationDisconnected", true);
    }

    @Test
    void movingBetweenPlansWithoutIntegrationsLeavesConnectionsAlone() {
        service.changePlanLocked(ws, Plan.PLUS, BillingInterval.MONTHLY);

        verifyNoInteractions(integrations);
    }
}
