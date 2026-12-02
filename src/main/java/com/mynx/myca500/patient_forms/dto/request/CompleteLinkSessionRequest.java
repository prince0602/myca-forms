package com.mynx.myca500.patient_forms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CompleteLinkSessionRequest(@NotBlank @Size(max = 500) String publicToken) {
}
