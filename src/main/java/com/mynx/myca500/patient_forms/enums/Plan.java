package com.mynx.myca500.patient_forms.enums;

import java.util.Arrays;
import java.util.List;


public enum Plan {
    FREE(false, 1, false),
    PLUS(true, 7, false),
    PRO(true, 7, true);

    private final boolean invitesAllowed;
    private final int maxUsers;
    private final boolean integrationsAllowed;

    Plan(boolean invitesAllowed, int maxUsers, boolean integrationsAllowed) {
        this.invitesAllowed = invitesAllowed;
        this.maxUsers = maxUsers;
        this.integrationsAllowed = integrationsAllowed;
    }

    public boolean allowsInvites() {
        return invitesAllowed;
    }

    public int maxUsers() {
        return maxUsers;
    }

    public boolean allowsIntegrations() {
        return integrationsAllowed;
    }

    public boolean isHigherThan(Plan other) {
        return compareTo(other) > 0;
    }

    public List<Plan> higherPlans() {
        return Arrays.stream(values()).filter(p -> p.isHigherThan(this)).toList();
    }
}
