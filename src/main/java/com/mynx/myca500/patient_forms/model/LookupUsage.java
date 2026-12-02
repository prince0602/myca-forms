package com.mynx.myca500.patient_forms.model;


public record LookupUsage(int used, int limit, int remaining, boolean warning, boolean blocked) {

    public static LookupUsage of(int used, int limit, int warningPercent) {
        int remaining = Math.max(limit - used, 0);
        return new LookupUsage(used, limit, remaining, (long) used * 100 >= (long) limit * warningPercent,
                remaining == 0);
    }
}
