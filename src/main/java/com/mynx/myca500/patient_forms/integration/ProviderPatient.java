package com.mynx.myca500.patient_forms.integration;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

public record ProviderPatient(
        String externalId,
        String ehrId,
        String mrn,
        String firstName,
        String middleName,
        String lastName,
        LocalDate dob,
        String sex,
        String email,
        String phone,
        String cellPhone,
        String homePhone,
        String workPhone,
        String addressStreet,
        String addressCity,
        String addressState,
        String addressZip,
        String status,
        String inactivatedAt) {

    public String sourceId() {
        return mrn != null ? mrn : ehrId;
    }

    public String bestPhone() {
        return phone != null ? phone : cellPhone != null ? cellPhone : homePhone != null ? homePhone : workPhone;
    }

    public String formattedAddress() {
        String stateZip = join(" ", addressState, addressZip);
        String joined = join(", ", addressStreet, addressCity, stateZip);
        return joined.isEmpty() ? null : joined;
    }
    public Map<String, Object> sourceFields() {
        Map<String, Object> fields = new LinkedHashMap<>();
        put(fields, "mrn", mrn);
        put(fields, "ehrId", ehrId);
        put(fields, "middleName", middleName);
        put(fields, "sex", sex);
        put(fields, "phone", phone);
        put(fields, "cellPhone", cellPhone);
        put(fields, "homePhone", homePhone);
        put(fields, "workPhone", workPhone);
        put(fields, "status", status);
        put(fields, "inactivatedAt", inactivatedAt);
        return fields;
    }

    private static void put(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    private static String join(String separator, String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part != null && !part.isBlank()) {
                if (!sb.isEmpty()) {
                    sb.append(separator);
                }
                sb.append(part.trim());
            }
        }
        return sb.toString();
    }
}
