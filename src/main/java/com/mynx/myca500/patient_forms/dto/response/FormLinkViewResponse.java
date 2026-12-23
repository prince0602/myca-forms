package com.mynx.myca500.patient_forms.dto.response;

import com.mynx.myca500.patient_forms.enums.LinkState;

import java.time.Instant;

public record FormLinkViewResponse(
        LinkState state,
        String link,
        Instant expiresAt,
        String recipientEmail,
        boolean canRegenerate) {
}
