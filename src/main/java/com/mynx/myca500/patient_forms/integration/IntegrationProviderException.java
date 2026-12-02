package com.mynx.myca500.patient_forms.integration;


public class IntegrationProviderException extends RuntimeException {

    public enum Reason {
        UNAUTHORIZED,
        REJECTED,
        UNAVAILABLE
    }

    private final Reason reason;

    public IntegrationProviderException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public IntegrationProviderException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
