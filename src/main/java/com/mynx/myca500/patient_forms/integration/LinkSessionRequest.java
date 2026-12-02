package com.mynx.myca500.patient_forms.integration;

import com.mynx.myca500.patient_forms.enums.IntegrationProduct;

public record LinkSessionRequest(String userRef, String orgRef, IntegrationProduct product,
                                 String emrInstanceDomain, String existingAccessToken) {

    public boolean updateMode() {
        return existingAccessToken != null;
    }
}
