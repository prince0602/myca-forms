package com.mynx.myca500.patient_forms.dto;

import com.mynx.myca500.patient_forms.enums.DeliveryMethod;

import java.time.Instant;

/**
 * @param emailMessageId provider message id when the link was emailed, otherwise null
 * @param deliveryMethod EMAIL when the link was emailed, LINK when it was only returned
 */
public record FormLinkResponse(
        String sentFormId,
        String templateId,
        int templateVersion,
        String token,
        String link,
        Instant expiresAt,
        String emailMessageId,
        DeliveryMethod deliveryMethod) {
}
