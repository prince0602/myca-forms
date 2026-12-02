package com.mynx.myca500.patient_forms.config;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

import java.util.Map;

class OnNonBlankPropertyCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        Map<String, Object> attributes = metadata.getAnnotationAttributes(ConditionalOnNonBlankProperty.class.getName());
        if (attributes == null) {
            return false;
        }
        String name = (String) attributes.get("value");
        return StringUtils.hasText(context.getEnvironment().getProperty(name));
    }
}
