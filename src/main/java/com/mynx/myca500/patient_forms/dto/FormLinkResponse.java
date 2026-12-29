package com.mynx.myca500.patient_forms.dto;

import java.time.Instant;


public record FormLinkResponse(
        String sentFormId,
        String templateId,
        int templateVersion,
        String token,
        String link,
        Instant expiresAt,
        String emailMessageId) {
}
