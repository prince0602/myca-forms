package com.mynx.myca500.patient_forms.dto.request;

import com.mynx.myca500.patient_forms.enums.DeliveryMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.UUID;

/**
 * @param deliveryMethod optional; defaults to EMAIL when the recipient has an email, otherwise LINK
 */
public record SendFormToRecipientRequest(
        @NotNull UUID templateId,
        @Positive Integer expiresInHours,
        @NotNull @Valid RecipientDetails recipient,
        UUID recipientId,
        DeliveryMethod deliveryMethod) {
}
