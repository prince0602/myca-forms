package com.mynx.myca500.patient_forms.admin;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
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

    Map<String, Object> auditDetails(Instant at) {
        Map<String, Object> details = new HashMap<>();
        details.put("reason", reason);
        details.put("source", source);
        details.put("operatorEmail", email);
        if (SOURCE_SCRIPT.equals(source)) {
            details.put("osUser", String.valueOf(osUser));
            details.put("host", String.valueOf(host));
        }
        details.put("at", at.toString());
        return details;
    }
}
