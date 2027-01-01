package com.mynx.myca500.patient_forms.util;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class BillingCycleUtilTest {

    @Test
    void nextRefreshIsOneMonthAfterAnchorWithinFirstCycle() {
        Instant anchor = Instant.parse("2026-03-10T09:00:00Z");
        assertThat(BillingCycleUtil.nextRefreshAfter(anchor, anchor)).isEqualTo("2026-04-10T09:00:00Z");
        assertThat(BillingCycleUtil.nextRefreshAfter(anchor, Instant.parse("2026-04-10T08:59:59Z")))
                .isEqualTo("2026-04-10T09:00:00Z");
    }

    @Test
    void refreshExactlyAtBoundaryMovesToNextMonth() {
        Instant anchor = Instant.parse("2026-03-10T09:00:00Z");
        assertThat(BillingCycleUtil.nextRefreshAfter(anchor, Instant.parse("2026-04-10T09:00:00Z")))
                .isEqualTo("2026-05-10T09:00:00Z");
    }

    @Test
    void monthEndAnchorDoesNotDrift() {
        Instant anchor = Instant.parse("2026-01-31T12:00:00Z");
        assertThat(BillingCycleUtil.nextRefreshAfter(anchor, Instant.parse("2026-02-01T00:00:00Z")))
                .isEqualTo("2026-02-28T12:00:00Z");
        assertThat(BillingCycleUtil.nextRefreshAfter(anchor, Instant.parse("2026-03-01T00:00:00Z")))
                .isEqualTo("2026-03-31T12:00:00Z");
    }

    @Test
    void skipsMissedCyclesForIdleWorkspaces() {
        Instant anchor = Instant.parse("2025-06-15T00:00:00Z");
        assertThat(BillingCycleUtil.nextRefreshAfter(anchor, Instant.parse("2026-11-27T10:00:00Z")))
                .isEqualTo("2026-12-15T00:00:00Z");
    }

    @Test
    void refreshDueWhenMissingOrPassed() {
        Instant now = Instant.parse("2026-11-27T10:00:00Z");
        assertThat(BillingCycleUtil.isRefreshDue(null, now)).isTrue();
        assertThat(BillingCycleUtil.isRefreshDue(now, now)).isTrue();
        assertThat(BillingCycleUtil.isRefreshDue(now.plusSeconds(1), now)).isFalse();
    }

    @Test
    void daysUntilRoundsUp() {
        Instant now = Instant.parse("2026-11-27T10:00:00Z");
        assertThat(BillingCycleUtil.daysUntil(now.plusSeconds(3600), now)).isEqualTo(1);
        assertThat(BillingCycleUtil.daysUntil(Instant.parse("2026-12-04T10:00:00Z"), now)).isEqualTo(7);
        assertThat(BillingCycleUtil.daysUntil(now.minusSeconds(10), now)).isZero();
    }
}
