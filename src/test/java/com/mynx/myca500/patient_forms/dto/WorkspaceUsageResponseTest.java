package com.mynx.myca500.patient_forms.dto;

import com.mynx.myca500.patient_forms.dto.response.WorkspaceUsageResponse;
import com.mynx.myca500.patient_forms.enums.BillingInterval;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.model.UsageSnapshot;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WorkspaceUsageResponseTest {

    static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");

    @Test
    void freeWorkspaceGetsPlusAnnualOfferPreselected() {
        UsageSnapshot usage = new UsageSnapshot(Plan.FREE, null, 20, false, 12, 0, Instant.parse("2026-12-10T00:00:00Z"));

        WorkspaceUsageResponse r = WorkspaceUsageResponse.from(usage, Map.of(Plan.PLUS, 400, Plan.PRO, 1100), NOW);

        assertThat(r.canInvite()).isFalse();
        assertThat(r.integrationsEnabled()).isFalse();
        assertThat(r.daysUntilRefresh()).isEqualTo(13);
        assertThat(r.upgradeOffer().plan()).isEqualTo(Plan.PLUS);
        assertThat(r.upgradeOffer().defaultInterval()).isEqualTo(BillingInterval.ANNUAL);
        assertThat(r.upgradeOffer().monthlyLimit()).isEqualTo(400);
        assertThat(r.upgradeOffer().prices().get(0).savingsLabel()).isEqualTo("save $21/mo");
        assertThat(r.upgradeOffer().prices().get(0).chargeCents()).isEqualTo(118_800);
    }

    @Test
    void freeWorkspaceIsOfferedPlusThenPro() {
        UsageSnapshot usage = new UsageSnapshot(Plan.FREE, null, 20, false, 0, 0, NOW.plusSeconds(86_400));

        WorkspaceUsageResponse r = WorkspaceUsageResponse.from(usage, Map.of(Plan.PLUS, 400, Plan.PRO, 1100), NOW);

        assertThat(r.upgradeOffers()).extracting(WorkspaceUsageResponse.UpgradeOffer::plan)
                .containsExactly(Plan.PLUS, Plan.PRO);
        assertThat(r.upgradeOffers().get(0).integrations()).isFalse();
        assertProOffer(r.upgradeOffers().get(1));
    }

    @Test
    void plusWorkspaceShowsActualLimitAndBonusAndIsOfferedPro() {
        UsageSnapshot usage = new UsageSnapshot(Plan.PLUS, BillingInterval.ANNUAL, 420, true, 182, 50, NOW.plusSeconds(86_400));

        WorkspaceUsageResponse r = WorkspaceUsageResponse.from(usage, Map.of(Plan.PRO, 1100), NOW);

        assertThat(r.formsUsed()).isEqualTo(182);
        assertThat(r.monthlyLimit()).isEqualTo(420);
        assertThat(r.bonusFormsRemaining()).isEqualTo(50);
        assertThat(r.upgradeOffer()).isNull();
        assertThat(r.canInvite()).isTrue();
        assertThat(r.integrationsEnabled()).isFalse();
        assertThat(r.upgradeOffers()).hasSize(1);
        assertProOffer(r.upgradeOffers().get(0));
    }

    @Test
    void proWorkspaceHasIntegrationsAndNoOffers() {
        UsageSnapshot usage = new UsageSnapshot(Plan.PRO, BillingInterval.MONTHLY, 1100, false, 300, 0, NOW.plusSeconds(86_400));

        WorkspaceUsageResponse r = WorkspaceUsageResponse.from(usage, Map.of(), NOW);

        assertThat(r.integrationsEnabled()).isTrue();
        assertThat(r.canInvite()).isTrue();
        assertThat(r.maxUsers()).isEqualTo(7);
        assertThat(r.upgradeOffer()).isNull();
        assertThat(r.upgradeOffers()).isEmpty();
    }

    private static void assertProOffer(WorkspaceUsageResponse.UpgradeOffer pro) {
        assertThat(pro.plan()).isEqualTo(Plan.PRO);
        assertThat(pro.defaultInterval()).isEqualTo(BillingInterval.MONTHLY);
        assertThat(pro.monthlyLimit()).isEqualTo(1100);
        assertThat(pro.maxUsers()).isEqualTo(7);
        assertThat(pro.integrations()).isTrue();
        assertThat(pro.prices()).singleElement().satisfies(p -> {
            assertThat(p.interval()).isEqualTo(BillingInterval.MONTHLY);
            assertThat(p.chargeCents()).isEqualTo(33_900);
            assertThat(p.monthlyEquivalentCents()).isEqualTo(33_900);
            assertThat(p.savingsLabel()).isNull();
        });
    }
}
