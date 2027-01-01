package com.mynx.myca500.patient_forms.dto;

import jakarta.validation.constraints.Positive;


public record ResendFormRequest(@Positive Integer expiresInHours) {
}
