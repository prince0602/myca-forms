package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.request.ActivateIntegrationRequest;
import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.enums.AuditAction;
import com.mynx.myca500.patient_forms.enums.IntegrationStatus;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.model.ClientInfo;
import com.mynx.myca500.patient_forms.repository.IntegrationConnectionRepository;
import com.mynx.myca500.patient_forms.repository.RecipientSourceLinkRepository;
import com.mynx.myca500.patient_forms.util.ClientInfoUtil;
import com.mynx.myca500.patient_forms.util.EmailUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IntegrationConnectionService {

    // SUBMITTED is included because a shared access token can read before the workspace has its own login.
    private static final EnumSet<IntegrationStatus> OPEN =
            EnumSet.of(IntegrationStatus.SUBMITTED, IntegrationStatus.LOGIN_ENTERED,
                    IntegrationStatus.ACTIVATED, IntegrationStatus.CONNECTED);

    private final IntegrationConnectionRepository connectionRepository;
    private final RecipientSourceLinkRepository linkRepository;
    private final AuditService auditService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Optional<IntegrationConnection> current(UUID workspaceId) {
        return connectionRepository.findFirstByWorkspaceIdAndStatusNot(workspaceId, IntegrationStatus.DISCONNECTED);
    }

    @Transactional(readOnly = true)
    public IntegrationConnection requireOpen(UUID workspaceId, String connectionId) {
        IntegrationConnection connection = RecipientService.parseId(connectionId)
                .flatMap(id -> connectionRepository.findByIdAndWorkspaceId(id, workspaceId))
                .orElseThrow(() -> new BusinessException(ErrorCode.INTEGRATION_NOT_FOUND));
        if (connection.getStatus() == IntegrationStatus.DISCONNECTED) {
            throw new BusinessException(ErrorCode.INTEGRATION_INVALID_STATE);
        }
        return connection;
    }

    @Transactional
    public IntegrationConnection create(UUID workspaceId, String workspacePublicId, UUID ownerId,
                                        ActivateIntegrationRequest request) {
        if (current(workspaceId).isPresent()) {
            throw new BusinessException(ErrorCode.INTEGRATION_ALREADY_ACTIVE);
        }
        ClientInfo client = ClientInfoUtil.current();
        IntegrationConnection c = new IntegrationConnection();
        c.setWorkspaceId(workspaceId);
        c.setCategory(request.product().category());
        c.setProduct(request.product());
        c.setStatus(IntegrationStatus.SUBMITTED);
        c.setPracticeName(request.practiceName());
        c.setAdminName(request.adminName());
        c.setAdminEmail(EmailUtil.normalize(request.adminEmail()));
        c.setAdminPhone(request.adminPhone());
        c.setLoginEntryMode(request.loginEntryMode());
        c.setEmrInstanceDomain(request.emrInstanceDomain());
        c.setUserNotUsedConfirmed(request.userNotUsedConfirmed());
        c.setContractAllowsIntegrations(request.contractAllowsIntegrations());
        c.setBaaVersion(request.baaVersion());
        c.setProPlanAgreed(request.proPlanAgreed());
        c.setSubmittedBy(ownerId);
        c.setSubmittedAt(clock.instant());
        c.setSubmittedIp(client.ip());
        c.setSubmittedUserAgent(client.userAgent());
        try {
            c = connectionRepository.saveAndFlush(c);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.INTEGRATION_ALREADY_ACTIVE);
        }
        auditService.record(AuditAction.INTEGRATION_ACTIVATED, ownerId, workspaceId, workspacePublicId, Map.of(
                "connectionId", c.getId().toString(), "product", c.getProduct().name(),
                "baaVersion", c.getBaaVersion()));
        return c;
    }

    @Transactional
    public IntegrationConnection storeLogin(UUID connectionId, String encryptedAccessToken, UUID ownerId,
                                            String workspacePublicId) {
        return storeLogin(connectionId, encryptedAccessToken, ownerId, workspacePublicId, Map.of());
    }

    @Transactional
    public IntegrationConnection storeLogin(UUID connectionId, String encryptedAccessToken, UUID ownerId,
                                            String workspacePublicId, Map<String, Object> extraAuditDetails) {
        IntegrationConnection c = connectionRepository.findById(connectionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTEGRATION_NOT_FOUND));
        if (c.getStatus() == IntegrationStatus.DISCONNECTED) {
            throw new BusinessException(ErrorCode.INTEGRATION_INVALID_STATE);
        }
        boolean reconnect = c.getStatus().hasLogin();
        c.setAccessTokenEncrypted(encryptedAccessToken);
        c.setStatus(IntegrationStatus.LOGIN_ENTERED);
        c.setNeedsAttention(false);
        c.setLoginEnteredAt(clock.instant());
        Map<String, Object> details = new HashMap<>(extraAuditDetails);
        details.put("connectionId", c.getId().toString());
        details.put("reconnect", reconnect);
        auditService.record(AuditAction.INTEGRATION_LOGIN_ENTERED, ownerId, c.getWorkspaceId(), workspacePublicId,
                details);
        return c;
    }

    @Transactional
    public IntegrationConnection disconnect(UUID connectionId, UUID actorId, String workspacePublicId) {
        IntegrationConnection c = connectionRepository.findById(connectionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTEGRATION_NOT_FOUND));
        if (c.getStatus() == IntegrationStatus.DISCONNECTED) {
            return c;
        }
        closeConnection(c, actorId, workspacePublicId, "OWNER");
        return c;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void disconnectForPlanChange(UUID workspaceId, String workspacePublicId) {
        current(workspaceId).ifPresent(c -> closeConnection(c, null, workspacePublicId, "PLAN_CHANGED"));
    }

    private void closeConnection(IntegrationConnection c, UUID actorId, String workspacePublicId, String reason) {
        Instant now = clock.instant();
        IntegrationStatus from = c.getStatus();
        c.setStatus(IntegrationStatus.DISCONNECTED);
        c.setAccessTokenEncrypted(null);
        c.setDisconnectedAt(now);
        c.setDisconnectedBy(actorId);
        int links = linkRepository.deactivateAll(c.getId(), now);
        Map<String, Object> details = new HashMap<>();
        details.put("connectionId", c.getId().toString());
        details.put("fromStatus", from.name());
        details.put("reason", reason);
        details.put("linksDeactivated", links);
        auditService.record(AuditAction.INTEGRATION_DISCONNECTED, actorId, c.getWorkspaceId(), workspacePublicId,
                details);
    }

    @Transactional
    public void recordReadSucceeded(UUID connectionId) {
        connectionRepository.markConnected(connectionId, clock.instant(), IntegrationStatus.CONNECTED, OPEN);
    }

    @Transactional
    public void markNeedsAttention(UUID connectionId) {
        connectionRepository.markNeedsAttention(connectionId, clock.instant(), IntegrationStatus.DISCONNECTED);
    }
}
