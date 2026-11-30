package com.mynx.myca500.patient_forms.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;


public record FormLinkRequest(
        @NotBlank @Size(max = 64) String patientId,
        @Email String email,
        @Positive Integer expiresInHours) {
}
