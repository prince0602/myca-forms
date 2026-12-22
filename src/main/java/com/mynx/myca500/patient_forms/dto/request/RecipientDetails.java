package com.mynx.myca500.patient_forms.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Recipient details entered on the "send form" prompt. Email is optional; when it is missing the
 * recipient must have a date of birth (checked in RecipientService, as a picked recipient may already have one).
 */
public record RecipientDetails(
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @Email @Size(max = 320) String email,
        @Pattern(regexp = "^\\+?[0-9 ()-]{7,25}$", message = "must be a valid phone number") String phoneNumber,
        @Size(max = 500) String address,
        @Past LocalDate dob) {

    public RecipientDetails {
        email = blankToNull(email);
        phoneNumber = blankToNull(phoneNumber);
        address = blankToNull(address);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
