package com.mynx.myca500.patient_forms.dto;

import com.mynx.myca500.patient_forms.enums.DeliveryMethod;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * @param deliveryMethod optional; defaults to EMAIL when an email is given, otherwise LINK
 */
public record FormLinkRequest(
        @NotBlank @Size(max = 64) String patientId,
        @Email String email,
        @Positive Integer expiresInHours,
        DeliveryMethod deliveryMethod) {
}
