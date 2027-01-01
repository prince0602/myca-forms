package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.request.UpgradePlanRequest;
import com.mynx.myca500.patient_forms.dto.response.WorkspaceUsageResponse;
import com.mynx.myca500.patient_forms.entity.Membership;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.entity.WorkspacePayment;
import com.mynx.myca500.patient_forms.enums.BillingInterval;
import com.mynx.myca500.patient_forms.enums.MembershipRole;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.model.UsageSnapshot;
import com.mynx.myca500.patient_forms.model.WorkspaceAccess;
import com.mynx.myca500.patient_forms.payment.PaymentGateway;
import com.mynx.myca500.patient_forms.payment.PaymentVerificationRequest;
import com.mynx.myca500.patient_forms.payment.VerifiedPayment;
import com.mynx.myca500.patient_forms.repository.WorkspacePaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class BillingServiceTest {

    static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");

    WorkspaceAccessService access = mock(WorkspaceAccessService.class);
    FormUsageService usage = mock(FormUsageService.class);
    PlanChangeService planChange = mock(PlanChangeService.class);
    WorkspacePaymentRepository payments = mock(WorkspacePaymentRepository.class);
    ObjectProvider<PaymentGateway> gatewayProvider = mock(ObjectProvider.class);
    PaymentGateway gateway = mock(PaymentGateway.class);
    BillingService service = new BillingService(access, usage, planChange, payments, gatewayProvider,
            new LookupUsageService(usage, Clock.fixed(NOW, ZoneOffset.UTC)), Clock.fixed(NOW, ZoneOffset.UTC));

    User owner = new User();
    Workspace ws = new Workspace();

    @BeforeEach
    void setUp() {
        owner.setId(UUID.randomUUID());
        ws.setId(UUID.randomUUID());
        ws.setPublicId("K7M2QX");
        ws.setPlan(Plan.FREE);
        Membership m = new Membership();
        m.setRole(MembershipRole.OWNER);
        when(access.requireOwner(owner.getId(), "K7M2QX")).thenReturn(new WorkspaceAccess(ws, m));
        when(payments.findByPaymentReference(any())).thenReturn(Optional.empty());
        when(usage.snapshot(any())).thenAnswer(inv -> {
            Workspace w = inv.getArgument(0);
            return new UsageSnapshot(w.getPlan(), w.getBillingInterval(), 400, false, 0, 0, NOW.plusSeconds(86_400));
        });
        when(usage.planDefaults(any())).thenReturn(Map.of(Plan.PLUS, 400, Plan.PRO, 1100));
    }

    @Test
    void plusWorkspaceUpgradesToProMonthly() {
        ws.setPlan(Plan.PLUS);
        when(gatewayProvider.getIfAvailable()).thenReturn(gateway);
        when(gateway.verify(any())).thenReturn(new VerifiedPayment("pi_3", 33_900, "USD"));
        Workspace upgraded = new Workspace();
        upgraded.setId(ws.getId());
        upgraded.setPlan(Plan.PRO);
        upgraded.setBillingInterval(BillingInterval.MONTHLY);
        when(planChange.applyPaidUpgrade(eq(ws.getId()), eq(Plan.PRO), eq(BillingInterval.MONTHLY), any(), eq(owner.getId())))
                .thenReturn(upgraded);

        WorkspaceUsageResponse response = service.upgrade(owner, "K7M2QX",
                new UpgradePlanRequest(Plan.PRO, BillingInterval.MONTHLY, "pi_3"));

        ArgumentCaptor<PaymentVerificationRequest> req = ArgumentCaptor.forClass(PaymentVerificationRequest.class);
        verify(gateway).verify(req.capture());
        assertThat(req.getValue().expectedAmountCents()).isEqualTo(33_900);
        assertThat(response.plan()).isEqualTo(Plan.PRO);
        assertThat(response.integrationsEnabled()).isTrue();
    }

    @Test
    void proIsMonthlyOnly() {
        assertCode(() -> service.upgrade(owner, "K7M2QX",
                new UpgradePlanRequest(Plan.PRO, BillingInterval.ANNUAL, "pi_1")), ErrorCode.PLAN_NOT_PURCHASABLE);
    }

    @Test
    void proWorkspaceCannotBuyPlus() {
        ws.setPlan(Plan.PRO);
        assertCode(() -> service.upgrade(owner, "K7M2QX", annual("pi_1")), ErrorCode.PLAN_DOWNGRADE_NOT_SUPPORTED);
        verify(gatewayProvider, never()).getIfAvailable();
    }

    @Test
    void refundsWhenConcurrentHigherUpgradeWon() {
        when(gatewayProvider.getIfAvailable()).thenReturn(gateway);
        when(gateway.verify(any())).thenReturn(new VerifiedPayment("pi_4", 118_800, "USD"));
        when(planChange.applyPaidUpgrade(any(), any(), any(), any(), any()))
                .thenThrow(new BusinessException(ErrorCode.PLAN_DOWNGRADE_NOT_SUPPORTED));

        assertCode(() -> service.upgrade(owner, "K7M2QX", annual("pi_4")), ErrorCode.PLAN_DOWNGRADE_NOT_SUPPORTED);
        verify(gateway).refund("pi_4");
    }

    @Test
    void failsClosedWhenNoGatewayConfigured() {
        when(gatewayProvider.getIfAvailable()).thenReturn(null);
        assertCode(() -> service.upgrade(owner, "K7M2QX", annual("pi_1")), ErrorCode.PAYMENT_NOT_CONFIGURED);
        verify(planChange, never()).applyPaidUpgrade(any(), any(), any(), any(), any());
    }

    @Test
    void verifiesAnnualAmountThenUpgrades() {
        when(gatewayProvider.getIfAvailable()).thenReturn(gateway);
        when(gateway.verify(any())).thenReturn(new VerifiedPayment("pi_1", 118_800, "USD"));
        Workspace upgraded = new Workspace();
        upgraded.setId(ws.getId());
        upgraded.setPlan(Plan.PLUS);
        upgraded.setBillingInterval(BillingInterval.ANNUAL);
        when(planChange.applyPaidUpgrade(eq(ws.getId()), eq(Plan.PLUS), eq(BillingInterval.ANNUAL), any(), eq(owner.getId())))
                .thenReturn(upgraded);

        WorkspaceUsageResponse response = service.upgrade(owner, "K7M2QX", annual("pi_1"));

        ArgumentCaptor<PaymentVerificationRequest> req = ArgumentCaptor.forClass(PaymentVerificationRequest.class);
        verify(gateway).verify(req.capture());
        assertThat(req.getValue().expectedAmountCents()).isEqualTo(118_800);
        assertThat(req.getValue().workspaceId()).isEqualTo("K7M2QX");
        assertThat(response.plan()).isEqualTo(Plan.PLUS);
        assertThat(response.upgradeOffer()).isNull();
    }

    @Test
    void retryWithSamePaymentIsIdempotent() {
        WorkspacePayment done = new WorkspacePayment();
        done.setWorkspaceId(ws.getId());
        when(payments.findByPaymentReference("pi_1")).thenReturn(Optional.of(done));

        service.upgrade(owner, "K7M2QX", annual("pi_1"));

        verify(gatewayProvider, never()).getIfAvailable();
        verify(planChange, never()).applyPaidUpgrade(any(), any(), any(), any(), any());
    }

    @Test
    void paymentFromAnotherWorkspaceIsRejected() {
        WorkspacePayment other = new WorkspacePayment();
        other.setWorkspaceId(UUID.randomUUID());
        when(payments.findByPaymentReference("pi_1")).thenReturn(Optional.of(other));
        assertCode(() -> service.upgrade(owner, "K7M2QX", annual("pi_1")), ErrorCode.PAYMENT_ALREADY_USED);
    }

    @Test
    void freePlanCannotBePurchased() {
        assertCode(() -> service.upgrade(owner, "K7M2QX",
                new UpgradePlanRequest(Plan.FREE, BillingInterval.MONTHLY, "pi_1")), ErrorCode.PLAN_NOT_PURCHASABLE);
    }

    @Test
    void refundsWhenConcurrentUpgradeWon() {
        when(gatewayProvider.getIfAvailable()).thenReturn(gateway);
        when(gateway.verify(any())).thenReturn(new VerifiedPayment("pi_2", 118_800, "USD"));
        when(planChange.applyPaidUpgrade(any(), any(), any(), any(), any()))
                .thenThrow(new BusinessException(ErrorCode.ALREADY_ON_PLAN));

        assertCode(() -> service.upgrade(owner, "K7M2QX", annual("pi_2")), ErrorCode.ALREADY_ON_PLAN);
        verify(gateway).refund("pi_2");
    }

    private static UpgradePlanRequest annual(String ref) {
        return new UpgradePlanRequest(Plan.PLUS, BillingInterval.ANNUAL, ref);
    }

    private static void assertCode(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(code);
    }
}
