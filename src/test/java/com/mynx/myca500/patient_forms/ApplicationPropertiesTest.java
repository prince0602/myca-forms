package com.mynx.myca500.patient_forms;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

class ApplicationPropertiesTest {

    @Test
    void myAppUrlIsDefinedInBaseProperties() throws Exception {
        Properties props = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        assertThat(props.getProperty("my.app.url")).isEqualTo("xxx");
    }

    @Test
    void myAppUrlIsNotOverriddenByProdProfile() throws Exception {
        Properties prod = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application-prod.properties"));
        assertThat(prod.getProperty("my.app.url")).isNull();
    }
}
