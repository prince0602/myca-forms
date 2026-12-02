package com.mynx.myca500.patient_forms.enums;


public enum IntegrationStatus {
    SUBMITTED,
    LOGIN_ENTERED,
    ACTIVATED,
    CONNECTED,
    DISCONNECTED;

    public boolean hasLogin() {
        return this == LOGIN_ENTERED || this == ACTIVATED || this == CONNECTED;
    }
}
