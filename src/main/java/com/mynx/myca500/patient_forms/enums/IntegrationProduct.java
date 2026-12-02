package com.mynx.myca500.patient_forms.enums;


public enum IntegrationProduct {
    ECLINICALWORKS(IntegrationCategory.EMR, "eClinicalWorks", true),
    ATHENAHEALTH(IntegrationCategory.EMR, "athenahealth", false),
    PRACTICE_FUSION(IntegrationCategory.EMR, "Practice Fusion", false),
    MODMED_EMA(IntegrationCategory.EMR, "ModMed EMA", false),
    MODMED_GASTRO(IntegrationCategory.EMR, "ModMed Gastro", false);

    private final IntegrationCategory category;
    private final String displayName;
    private final boolean available;

    IntegrationProduct(IntegrationCategory category, String displayName, boolean available) {
        this.category = category;
        this.displayName = displayName;
        this.available = available;
    }

    public boolean isAvailable() {
        return available;
    }

    public IntegrationCategory category() {
        return category;
    }

    public String displayName() {
        return displayName;
    }
}
