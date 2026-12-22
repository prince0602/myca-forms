package com.mynx.myca500.patient_forms.dto.request;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RecipientDetailsValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void init() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void close() {
        factory.close();
    }

    @Test
    void emailIsOptional() {
        RecipientDetails d = new RecipientDetails("Jane", "Doe", null, null, null, LocalDate.of(1980, 1, 1));
        assertThat(validator.validate(d)).isEmpty();
    }

    @Test
    void blankEmailIsTreatedAsMissing() {
        RecipientDetails d = new RecipientDetails("Jane", "Doe", "  ", null, null, null);
        assertThat(d.email()).isNull();
        assertThat(validator.validate(d)).isEmpty();
    }

    @Test
    void invalidEmailIsStillRejected() {
        RecipientDetails d = new RecipientDetails("Jane", "Doe", "not-an-email", null, null, null);
        Set<ConstraintViolation<RecipientDetails>> violations = validator.validate(d);
        assertThat(violations).extracting(v -> v.getPropertyPath().toString()).containsExactly("email");
    }

    @Test
    void emailIsTrimmed() {
        assertThat(new RecipientDetails("Jane", "Doe", " jane@x.com ", null, null, null).email())
                .isEqualTo("jane@x.com");
    }
}
