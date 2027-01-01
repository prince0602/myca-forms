package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.model.LookupUsage;
import com.mynx.myca500.patient_forms.repository.PlanLimitRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceBonusRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LookupUsageServiceTest {

    static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    WorkspaceRepository workspaces = mock(WorkspaceRepository.class);
    FormUsageService usage = new FormUsageService(workspaces, mock(PlanLimitRepository.class),
            mock(WorkspaceBonusRepository.class), clock);
    LookupUsageService service = new LookupUsageService(usage, clock);
    Workspace ws = new Workspace();

    @BeforeEach
    void setUp() {
        ws.setId(UUID.randomUUID());
        ws.setPlan(Plan.PRO);
        ws.setBillingAnchorAt(Instant.parse("2026-11-10T00:00:00Z"));
        ws.setUsageRefreshAt(Instant.parse("2026-12-10T00:00:00Z"));
        when(workspaces.lockById(ws.getId())).thenReturn(Optional.of(ws));
    }

    @Test
    void consumesUpToTheCapThenBlocks() {
        ws.setLookupsUsed(2_999);

        LookupUsage after = service.consume(ws.getId(), 1);

        assertThat(after.used()).isEqualTo(3_000);
        assertThat(after.blocked()).isTrue();
        assertThatThrownBy(() -> service.consume(ws.getId(), 1))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.LOOKUP_LIMIT_REACHED));
        assertThat(ws.getLookupsUsed()).isEqualTo(3_000);
    }

    @Test
    void twoLookupRequestNeedsTwoLeft() {
        ws.setLookupsUsed(2_999);

        assertThatThrownBy(() -> service.consume(ws.getId(), 2)).isInstanceOf(BusinessException.class);
        assertThat(ws.getLookupsUsed()).isEqualTo(2_999);
    }

    @Test
    void warnsFromEightyPercent() {
        assertThat(LookupUsage.of(2_399, 3_000, 80).warning()).isFalse();
        assertThat(LookupUsage.of(2_400, 3_000, 80).warning()).isTrue();
    }

    @Test
    void newCycleResetsLookupsWithForms() {
        ws.setUsageRefreshAt(Instant.parse("2026-11-30T00:00:00Z"));
        ws.setLookupsUsed(3_000);
        ws.setFormsUsed(5);

        assertThat(service.current(ws).used()).isZero();
        LookupUsage after = service.consume(ws.getId(), 1);

        assertThat(after.used()).isEqualTo(1);
        assertThat(ws.getFormsUsed()).isZero();
    }
}
