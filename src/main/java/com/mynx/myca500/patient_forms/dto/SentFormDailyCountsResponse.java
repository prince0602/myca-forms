package com.mynx.myca500.patient_forms.dto;

import java.time.LocalDate;
import java.util.List;


public record SentFormDailyCountsResponse(
        LocalDate from,
        LocalDate to,
        String timezone,
        long total,
        List<DailyCount> days) {

    public record DailyCount(LocalDate date, long count) {
    }
}
