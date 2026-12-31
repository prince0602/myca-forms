package com.mynx.myca500.patient_forms.admin;

import java.util.UUID;


public record AdminOperator(UUID userId, String email, String osUser, String host, String reason, String source) {

    static final String SOURCE_SCRIPT = "usage-admin";
    static final String SOURCE_API = "admin-api";

    public AdminOperator(UUID userId, String email, String osUser, String host, String reason) {
        this(userId, email, osUser, host, reason, SOURCE_SCRIPT);
    }

    /** An operator signed in over HTTP. The audit row's own IP and user agent replace the OS user and host. */
    public static AdminOperator api(UUID userId, String email, String reason) {
        return new AdminOperator(userId, email, null, null, reason.trim(), SOURCE_API);
    }
}
