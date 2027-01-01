package com.mynx.myca500.patient_forms.dto;

import com.mynx.myca500.patient_forms.dto.request.ActivateIntegrationRequest;
import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.enums.LoginEntryMode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ActivateIntegrationRequestTest {

    static ValidatorFactory factory;
    static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    void adminNameAndPhoneMayBeOmitted() {
        ActivateIntegrationRequest request = request(null, "ana@example.com", null);

        assertThat(validator.validate(request)).isEmpty();
        assertThat(request.adminName()).isNull();
        assertThat(request.adminPhone()).isNull();
    }

    @Test
    void blankAdminNameAndPhoneBecomeNull() {
        ActivateIntegrationRequest request = request("   ", "ana@example.com", "");

        assertThat(validator.validate(request)).isEmpty();
        assertThat(request.adminName()).isNull();
        assertThat(request.adminPhone()).isNull();
    }

    @Test
    void phoneThatIsSentMustStillBeValid() {
        assertThat(fields(validator.validate(request(null, "ana@example.com", "abc")))).containsExactly("adminPhone");
    }

    @Test
    void adminEmailIsStillRequired() {
        assertThat(fields(validator.validate(request("Ana Admin", " ", "(555) 123-4567")))).containsExactly("adminEmail");
        assertThat(fields(validator.validate(request("Ana Admin", null, "(555) 123-4567")))).containsExactly("adminEmail");
    }

    static Set<String> fields(Set<ConstraintViolation<ActivateIntegrationRequest>> violations) {
        return violations.stream().map(v -> v.getPropertyPath().toString())
                .collect(java.util.stream.Collectors.toSet());
    }

    static ActivateIntegrationRequest request(String adminName, String adminEmail, String adminPhone) {
        return new ActivateIntegrationRequest(IntegrationProduct.ECLINICALWORKS, "Sunrise Clinic", adminName,
                adminEmail, adminPhone, LoginEntryMode.SELF, "https://clinic.example.com", true, true, "2026.2", true);
    }
}
