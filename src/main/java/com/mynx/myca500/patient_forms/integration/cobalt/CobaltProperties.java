package com.mynx.myca500.patient_forms.integration.cobalt;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;


@ConfigurationProperties("integrations.cobalt")
public record CobaltProperties(
        @DefaultValue("https://api.usecobalt.com") String baseUrl,
        String clientId,
        String clientSecret,
        String accessToken,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("30s") Duration readTimeout) {
}
