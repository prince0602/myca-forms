package com.mynx.myca500.patient_forms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record AdminGrantBonusRequest(
        @NotNull @Positive Integer amount,
        @NotBlank @Size(max = 255) String reason) {
}
