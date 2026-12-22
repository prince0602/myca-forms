package com.mynx.myca500.patient_forms.dto;

import com.mynx.myca500.patient_forms.enums.DeliveryMethod;

import java.time.Instant;

/**
 * Response of send-form-link. {@code messageId} keeps the shape of the former EmailSentResponse
 * (null when the link was not emailed); the remaining fields are additive.
 */
public record SendFormLinkResponse(
        String messageId,
        String sentFormId,
        String link,
        Instant expiresAt,
        DeliveryMethod deliveryMethod) {

    public static SendFormLinkResponse from(FormLinkResponse created) {
        return new SendFormLinkResponse(created.emailMessageId(), created.sentFormId(), created.link(),
                created.expiresAt(), created.deliveryMethod());
    }
}
