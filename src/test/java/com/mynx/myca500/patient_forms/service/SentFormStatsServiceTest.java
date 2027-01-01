package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.SentFormDailyCountsResponse;
import com.mynx.myca500.patient_forms.exception.ValidationException;
import com.mynx.myca500.patient_forms.repository.SentFormRepository;
import com.mynx.myca500.patient_forms.repository.SentFormRepository.DailySentCount;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SentFormStatsServiceTest {

    SentFormRepository repo = mock(SentFormRepository.class);
    Clock clock = Clock.fixed(Instant.parse("2026-12-07T20:00:00Z"), ZoneOffset.UTC);
    SentFormStatsService service = new SentFormStatsService(repo, clock);
    UUID ws = UUID.randomUUID();

    @Test
    void fillsMissingDaysWithZeroAndTotals() {
        when(repo.countDailyByWorkspace(eq(ws), any(), any(), eq("UTC")))
                .thenReturn(List.of(row("2026-12-01", 3), row("2026-12-03", 2)));

        SentFormDailyCountsResponse r = service.dailyCounts(ws, null,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), null);

        assertThat(r.total()).isEqualTo(5);
        assertThat(r.timezone()).isEqualTo("UTC");
        assertThat(r.days()).extracting(SentFormDailyCountsResponse.DailyCount::count).containsExactly(3L, 0L, 2L, 0L);
        verify(repo).countDailyByWorkspace(ws, Instant.parse("2026-12-01T00:00:00Z"),
                Instant.parse("2026-12-05T00:00:00Z"), "UTC");
    }

    @Test
    void defaultsToLast30DaysEndingTodayInZone() {
        // 20:00 UTC on Dec 7 is already Dec 8 in Kolkata
        SentFormDailyCountsResponse r = service.dailyCounts(ws, null, null, null, "Asia/Kolkata");

        assertThat(r.to()).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(r.from()).isEqualTo(LocalDate.of(2026, 11, 9));
        assertThat(r.days()).hasSize(30);
        verify(repo).countDailyByWorkspace(ws, Instant.parse("2026-11-08T18:30:00Z"),
                Instant.parse("2026-12-08T18:30:00Z"), "Asia/Kolkata");
    }

    @Test
    void usesTemplateQueryWhenTemplateGiven() {
        UUID template = UUID.randomUUID();
        service.dailyCounts(ws, template, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), null);

        verify(repo).countDailyByTemplate(eq(template), any(), any(), eq("UTC"));
        verify(repo, never()).countDailyByWorkspace(any(), any(), any(), anyString());
    }

    @Test
    void allows90DaysButRejects91() {
        LocalDate to = LocalDate.of(2026, 12, 7);
        assertThat(service.dailyCounts(ws, null, to.minusDays(89), to, null).days()).hasSize(90);

        assertThatThrownBy(() -> service.dailyCounts(ws, null, to.minusDays(90), to, null))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void rejectsInvertedRangeAndBadTimezones() {
        LocalDate d = LocalDate.of(2026, 12, 7);
        assertThatThrownBy(() -> service.dailyCounts(ws, null, d, d.minusDays(1), null))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.dailyCounts(ws, null, d, d, "Mars/Base"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.dailyCounts(ws, null, d, d, "+05:30"))
                .isInstanceOf(ValidationException.class);
        verifyNoInteractions(repo);
    }

    private static DailySentCount row(String day, long total) {
        return new DailySentCount() {
            public String getDay() { return day; }
            public long getTotal() { return total; }
        };
    }
}
