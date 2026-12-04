package com.mynx.myca500.patient_forms.dto.request;

import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.enums.LoginEntryMode;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ActivateIntegrationRequest(
        @NotNull IntegrationProduct product,
        @NotBlank @Size(max = 200) String practiceName,
        @Size(max = 200) String adminName,
        @NotBlank @Email @Size(max = 320) String adminEmail,
        @Pattern(regexp = "^\\+?[0-9 ()-]{7,25}$", message = "must be a valid phone number") String adminPhone,
        @NotNull LoginEntryMode loginEntryMode,
        @NotBlank @Size(max = 255)
        @Pattern(regexp = "^(https://)?[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?(\\.[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?)+(:[0-9]{1,5})?(/\\S*)?$",
                message = "must be a web address, e.g. ehr.example.com or https://ehr.example.com") String emrInstanceDomain,
        @AssertTrue(message = "must be confirmed") boolean userNotUsedConfirmed,
        @AssertTrue(message = "must be confirmed") boolean contractAllowsIntegrations,
        @NotBlank @Size(max = 20) String baaVersion,
        @AssertTrue(message = "must be confirmed") boolean proPlanAgreed) {

    public ActivateIntegrationRequest {
        practiceName = trim(practiceName);
        adminName = trimToNull(adminName);
        adminEmail = trim(adminEmail);
        adminPhone = trimToNull(adminPhone);
        emrInstanceDomain = trim(emrInstanceDomain);
        baaVersion = trim(baaVersion);
    }

    private static String trim(String s) {
        return s == null ? null : s.trim();
    }

    private static String trimToNull(String s) {
        String t = trim(s);
        return t == null || t.isEmpty() ? null : t;
    }
}
