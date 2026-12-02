package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.model.LookupUsage;
import com.mynx.myca500.patient_forms.util.BillingCycleUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;


@Service
@RequiredArgsConstructor
public class LookupUsageService {

    public static final int MONTHLY_LOOKUP_LIMIT = 3_000;
    public static final int WARNING_PERCENT = 80;

    private final FormUsageService formUsageService;
    private final Clock clock;


    @Transactional
    public LookupUsage consume(UUID workspaceId, int count) {
        Workspace workspace = formUsageService.lock(workspaceId);
        formUsageService.rolloverIfDue(workspace, clock.instant());
        if (workspace.getLookupsUsed() + count > MONTHLY_LOOKUP_LIMIT) {
            throw new BusinessException(ErrorCode.LOOKUP_LIMIT_REACHED);
        }
        workspace.setLookupsUsed(workspace.getLookupsUsed() + count);
        return LookupUsage.of(workspace.getLookupsUsed(), MONTHLY_LOOKUP_LIMIT, WARNING_PERCENT);
    }
    public LookupUsage current(Workspace workspace) {
        boolean due = BillingCycleUtil.isRefreshDue(workspace.getUsageRefreshAt(), clock.instant());
        return LookupUsage.of(due ? 0 : workspace.getLookupsUsed(), MONTHLY_LOOKUP_LIMIT, WARNING_PERCENT);
    }
}
