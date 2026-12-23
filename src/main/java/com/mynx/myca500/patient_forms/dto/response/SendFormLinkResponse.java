package com.mynx.myca500.patient_forms.dto.response;

import java.time.Instant;

public record SendFormLinkResponse(
        String messageId,
        String link,
        String sentFormId,
        Instant expiresAt) {
}
