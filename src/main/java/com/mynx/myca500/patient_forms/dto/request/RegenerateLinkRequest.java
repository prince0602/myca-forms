package com.mynx.myca500.patient_forms.dto.request;

import jakarta.validation.constraints.Positive;

public record RegenerateLinkRequest(
        @Positive Integer expiresInHours,
        Boolean email) {
}
