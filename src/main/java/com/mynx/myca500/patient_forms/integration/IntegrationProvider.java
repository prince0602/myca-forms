package com.mynx.myca500.patient_forms.integration;


public interface IntegrationProvider {


//    String createLinkSession(LinkSessionRequest request);

//    String exchangeLinkToken(String publicToken);

    ProviderPatientPage searchPatients(String accessToken, PatientQuery query);
}
