package com.mynx.myca500.patient_forms.dto.response;

import com.mynx.myca500.patient_forms.enums.BillingInterval;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.model.UsageSnapshot;

import java.time.Instant;

public record AdminWorkspaceUsageResponse(
        String workspaceId,
        Plan plan,
        BillingInterval billingInterval,
        int monthlyLimit,
        boolean customLimit,
        int formsUsed,
        int monthlyFormsRemaining,
        long bonusFormsRemaining,
        boolean sendingBlocked,
        Instant refreshesAt) {

    public static AdminWorkspaceUsageResponse from(String workspaceId, UsageSnapshot usage) {
        return new AdminWorkspaceUsageResponse(workspaceId, usage.plan(), usage.billingInterval(),
                usage.monthlyLimit(), usage.customLimit(), usage.formsUsed(), usage.monthlyFormsRemaining(),
                usage.bonusFormsRemaining(), usage.sendingBlocked(), usage.refreshAt());
    }
}
