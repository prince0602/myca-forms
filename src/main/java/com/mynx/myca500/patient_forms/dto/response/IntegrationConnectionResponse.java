package com.mynx.myca500.patient_forms.dto.response;

import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.enums.IntegrationCategory;
import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.enums.IntegrationStatus;
import com.mynx.myca500.patient_forms.enums.LoginEntryMode;

import java.time.Instant;

public record IntegrationConnectionResponse(
        String id,
        IntegrationCategory category,
        IntegrationProduct product,
        String productName,
        IntegrationStatus status,
        boolean needsAttention,
        String practiceName,
        String adminName,
        String adminEmail,
        String adminPhone,
        LoginEntryMode loginEntryMode,
        String emrInstanceDomain,
        Instant submittedAt,
        Instant loginEnteredAt,
        Instant connectedAt,
        Instant disconnectedAt) {

    public static IntegrationConnectionResponse from(IntegrationConnection c) {
        return new IntegrationConnectionResponse(c.getId().toString(), c.getCategory(), c.getProduct(),
                c.getProduct().displayName(), c.getStatus(), c.isNeedsAttention(), c.getPracticeName(),
                c.getAdminName(), c.getAdminEmail(), c.getAdminPhone(), c.getLoginEntryMode(),
                c.getEmrInstanceDomain(), c.getSubmittedAt(), c.getLoginEnteredAt(), c.getConnectedAt(),
                c.getDisconnectedAt());
    }
}
