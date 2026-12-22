package com.mynx.myca500.patient_forms.dto.response;

import com.mynx.myca500.patient_forms.enums.DeliveryMethod;

import java.time.Instant;

public record SendFormResponse(
        String sentFormId,
        String recipientId,
        int templateVersion,
        Instant expiresAt,
        String messageId,
        String formUrl,
        DeliveryMethod deliveryMethod) {
}
