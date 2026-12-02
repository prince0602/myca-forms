package com.mynx.myca500.patient_forms.integration;

import java.time.LocalDate;

public record PatientQuery(String firstName, String lastName, LocalDate dob, int pageSize) {
}
