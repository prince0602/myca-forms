package com.mynx.myca500.patient_forms.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.Locale;

public record RecipientSearchRequest(
        @Size(max = 100) String firstName,
        @Size(max = 100) String lastName,
        @Email @Size(max = 320) String email,
        @Past LocalDate dob,
        boolean searchEmr) {

    public RecipientSearchRequest {
        firstName = blankToNull(firstName);
        lastName = blankToNull(lastName);
        email = blankToNull(email);
        email = email == null ? null : email.toLowerCase(Locale.ROOT);
    }

    @JsonIgnore
    @AssertTrue(message = "Provide at least one of firstName, lastName, email or dob")
    public boolean isAnyCriterion() {
        return firstName != null || lastName != null || email != null || dob != null;
    }

    @JsonIgnore
    public boolean hasName() {
        return firstName != null || lastName != null;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
