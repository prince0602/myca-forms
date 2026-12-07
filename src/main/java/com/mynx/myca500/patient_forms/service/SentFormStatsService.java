package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.SentFormDailyCountsResponse;
import com.mynx.myca500.patient_forms.dto.SentFormDailyCountsResponse.DailyCount;
import com.mynx.myca500.patient_forms.exception.ValidationException;
import com.mynx.myca500.patient_forms.repository.SentFormRepository;
import com.mynx.myca500.patient_forms.repository.SentFormRepository.DailySentCount;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SentFormStatsService {

    public static final int MAX_RANGE_DAYS = 90;
    public static final int DEFAULT_RANGE_DAYS = 30;

    private final SentFormRepository sentForms;
    private final Clock clock;


    public SentFormDailyCountsResponse dailyCounts(UUID workspaceId, UUID templateId,
                                                   LocalDate from, LocalDate to, String timezone) {
        ZoneId zone = parseZone(timezone);
        LocalDate end = to != null ? to : LocalDate.now(clock.withZone(zone));
        LocalDate start = from != null ? from : end.minusDays(DEFAULT_RANGE_DAYS - 1L);

        if (start.isAfter(end)) {
            throw new ValidationException("'from' must be on or before 'to'");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > MAX_RANGE_DAYS) {
            throw new ValidationException("Date range cannot exceed " + MAX_RANGE_DAYS + " days");
        }

        Instant fromInstant = start.atStartOfDay(zone).toInstant();
        Instant toInstant = end.plusDays(1).atStartOfDay(zone).toInstant();
        List<DailySentCount> rows = templateId == null
                ? sentForms.countDailyByWorkspace(workspaceId, fromInstant, toInstant, zone.getId())
                : sentForms.countDailyByTemplate(templateId, fromInstant, toInstant, zone.getId());

        Map<LocalDate, Long> byDay = rows.stream()
                .collect(Collectors.toMap(r -> LocalDate.parse(r.getDay()), DailySentCount::getTotal, Long::sum));

        List<DailyCount> series = new ArrayList<>((int) days);
        long total = 0;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            long count = byDay.getOrDefault(d, 0L);
            total += count;
            series.add(new DailyCount(d, count));
        }
        return new SentFormDailyCountsResponse(start, end, zone.getId(), total, series);
    }


    static ZoneId parseZone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return ZoneId.of("UTC");
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(timezone.trim());
        } catch (DateTimeException e) {
            throw new ValidationException("Invalid timezone: " + timezone);
        }
        if (zone.equals(ZoneOffset.UTC)) {
            return ZoneId.of("UTC");
        }
        if (zone instanceof ZoneOffset) {
            throw new ValidationException("Timezone must be a region id such as 'Asia/Kolkata', not an offset");
        }
        return zone;
    }
}
