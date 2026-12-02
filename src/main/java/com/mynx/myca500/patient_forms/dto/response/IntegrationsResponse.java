package com.mynx.myca500.patient_forms.dto.response;

import com.mynx.myca500.patient_forms.enums.IntegrationCategory;
import com.mynx.myca500.patient_forms.enums.IntegrationProduct;

import java.util.List;


public record IntegrationsResponse(boolean locked, boolean available, boolean canManage,
                                   List<Category> categories, IntegrationConnectionResponse connection) {

    public record Category(IntegrationCategory category, List<Product> products) {
    }

    public record Product(IntegrationProduct product, String name) {
    }
}
