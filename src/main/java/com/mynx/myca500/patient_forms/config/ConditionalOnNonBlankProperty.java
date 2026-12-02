package com.mynx.myca500.patient_forms.config;

import org.springframework.context.annotation.Conditional;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Matches only when the property is present and not blank. Unlike {@code @ConditionalOnProperty}, an empty value
 * (e.g. {@code key=${ENV_VAR:}} with the env var unset) counts as "not set", so optional features can be declared in
 * application.properties and stay off until their environment variable is provided.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
@Documented
@Conditional(OnNonBlankPropertyCondition.class)
public @interface ConditionalOnNonBlankProperty {

    /** The full property name, e.g. {@code integrations.token-encryption-key}. */
    String value();
}
