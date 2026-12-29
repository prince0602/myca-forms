package com.mynx.myca500.patient_forms.integration;


import java.util.Optional;

public interface IntegrationProvider {


//    String createLinkSession(LinkSessionRequest request);

//    String exchangeLinkToken(String publicToken);

    default Optional<String> sharedAccessToken() {
        return Optional.empty();
    }

    ProviderPatientPage searchPatients(String accessToken, PatientQuery query);
}
