package com.mynx.myca500.patient_forms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;


public record AdminRemoveCustomLimitRequest(@NotBlank @Size(max = 255) String reason) {
}
