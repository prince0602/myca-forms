package com.mynx.myca500.patient_forms.dto.response;

import com.mynx.myca500.patient_forms.enums.BillingInterval;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.model.LookupUsage;
import com.mynx.myca500.patient_forms.model.PlanPrice;
import com.mynx.myca500.patient_forms.model.UsageSnapshot;
import com.mynx.myca500.patient_forms.util.BillingCycleUtil;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record WorkspaceUsageResponse(
        Plan plan,
        BillingInterval billingInterval,
        int formsUsed,
        int monthlyLimit,
        int monthlyFormsRemaining,
        boolean customLimit,
        long bonusFormsRemaining,
        boolean sendingBlocked,
        Instant refreshesAt,
        long daysUntilRefresh,
        boolean canInvite,
        int maxUsers,
        boolean integrationsEnabled,
        UpgradeOffer upgradeOffer,
        List<UpgradeOffer> upgradeOffers,
        LookupUsage lookups) {

    public record UpgradeOffer(Plan plan, BillingInterval defaultInterval, int monthlyLimit, int maxUsers,
                               boolean integrations, List<PriceOption> prices) {
    }

    public record PriceOption(BillingInterval interval, long monthlyEquivalentCents, long chargeCents,
                              String currency, String savingsLabel) {
    }

    public static WorkspaceUsageResponse from(UsageSnapshot usage, Map<Plan, Integer> planDefaults, Instant now) {
        return from(usage, planDefaults, null, now);
    }


    public static WorkspaceUsageResponse from(UsageSnapshot usage, Map<Plan, Integer> planDefaults,
                                              LookupUsage lookups, Instant now) {
        Plan plan = usage.plan();
        List<UpgradeOffer> offers = plan.higherPlans().stream()
                .filter(p -> !PlanPrice.forPlan(p).isEmpty() && planDefaults.containsKey(p))
                .map(p -> offer(p, planDefaults.get(p)))
                .toList();
        UpgradeOffer legacyOffer = plan == Plan.FREE
                ? offers.stream().filter(o -> o.plan() == Plan.PLUS).findFirst().orElse(null)
                : null;
        return new WorkspaceUsageResponse(plan, usage.billingInterval(), usage.formsUsed(),
                usage.monthlyLimit(), usage.monthlyFormsRemaining(), usage.customLimit(),
                usage.bonusFormsRemaining(), usage.sendingBlocked(), usage.refreshAt(),
                BillingCycleUtil.daysUntil(usage.refreshAt(), now), plan.allowsInvites(),
                plan.maxUsers(), plan.allowsIntegrations(), legacyOffer, offers,
                plan.allowsIntegrations() ? lookups : null);
    }

    private static UpgradeOffer offer(Plan plan, int monthlyLimit) {
        List<PlanPrice> prices = PlanPrice.forPlan(plan);
        Long monthlyCents = prices.stream().filter(p -> p.interval() == BillingInterval.MONTHLY)
                .map(PlanPrice::monthlyEquivalentCents).findFirst().orElse(null);
        List<PriceOption> options = prices.stream().map(p -> option(p, savingsLabel(p, monthlyCents))).toList();
        return new UpgradeOffer(plan, prices.get(0).interval(), monthlyLimit, plan.maxUsers(),
                plan.allowsIntegrations(), options);
    }

    private static String savingsLabel(PlanPrice price, Long monthlyCents) {
        if (price.interval() == BillingInterval.MONTHLY || monthlyCents == null) {
            return null;
        }
        long savingsCents = monthlyCents - price.monthlyEquivalentCents();
        return savingsCents > 0 ? "save $" + savingsCents / 100 + "/mo" : null;
    }

    private static PriceOption option(PlanPrice price, String savingsLabel) {
        return new PriceOption(price.interval(), price.monthlyEquivalentCents(), price.chargeCents(),
                price.currency(), savingsLabel);
    }
}
