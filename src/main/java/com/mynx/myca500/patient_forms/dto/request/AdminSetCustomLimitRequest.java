package com.mynx.myca500.patient_forms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record AdminSetCustomLimitRequest(
        @NotNull @PositiveOrZero Integer monthlyLimit,
        @NotBlank @Size(max = 255) String reason) {
}
