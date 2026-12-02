package com.mynx.myca500.patient_forms.integration;

import java.util.List;


public record ProviderPatientPage(List<ProviderPatient> patients, long totalCount, boolean accessDegraded) {
}
