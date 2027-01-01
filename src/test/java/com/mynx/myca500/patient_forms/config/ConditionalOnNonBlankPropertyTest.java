package com.mynx.myca500.patient_forms.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class ConditionalOnNonBlankPropertyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(OptionalFeatureConfig.class);

    @Test
    void missingPropertySkipsBean() {
        runner.run(ctx -> assertThat(ctx).doesNotHaveBean(Feature.class));
    }

    @Test
    void emptyPropertySkipsBean() {
        runner.withPropertyValues("feature.key=")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(Feature.class));
    }

    @Test
    void blankPropertySkipsBean() {
        runner.withPropertyValues("feature.key=   ")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(Feature.class));
    }

    @Test
    void emptyPlaceholderDefaultSkipsBean() {
        runner.withPropertyValues("feature.key=${SOME_UNSET_ENV_VAR_FOR_TEST:}")
                .run(ctx -> assertThat(ctx).hasNotFailed().doesNotHaveBean(Feature.class));
    }

    @Test
    void valueCreatesBean() {
        runner.withPropertyValues("feature.key=abc")
                .run(ctx -> assertThat(ctx).hasSingleBean(Feature.class));
    }

    static class Feature {
    }

    @Configuration(proxyBeanMethods = false)
    static class OptionalFeatureConfig {

        @Bean
        @ConditionalOnNonBlankProperty("feature.key")
        Feature feature() {
            return new Feature();
        }
    }
}
