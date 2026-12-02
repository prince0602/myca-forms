package com.mynx.myca500.patient_forms.integration;

import org.springframework.boot.context.properties.ConfigurationProperties;


@ConfigurationProperties("integrations")
public record IntegrationsProperties(String tokenEncryptionKey) {
}
