package com.mynx.myca500.patient_forms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminAttachAccessTokenRequest(
        @NotBlank String accessToken,
        @NotBlank @Size(max = 255) String reason) {

    @Override
    public String toString() {
        return "AdminAttachAccessTokenRequest[accessToken=***, reason=" + reason + "]";
    }
}
