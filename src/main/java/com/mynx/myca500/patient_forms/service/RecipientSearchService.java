package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.request.RecipientSearchRequest;
import com.mynx.myca500.patient_forms.dto.response.RecipientSearchResponse;
import com.mynx.myca500.patient_forms.dto.response.RecipientSearchResponse.Match;
import com.mynx.myca500.patient_forms.dto.response.RecipientSearchResponse.Source;
import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.entity.Recipient;
import com.mynx.myca500.patient_forms.entity.RecipientSourceLink;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.integration.PatientQuery;
import com.mynx.myca500.patient_forms.integration.ProviderPatientPage;
import com.mynx.myca500.patient_forms.model.LookupUsage;
import com.mynx.myca500.patient_forms.repository.RecipientRepository;
import com.mynx.myca500.patient_forms.repository.RecipientSourceLinkRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecipientSearchService {

    static final int MAX_MATCHES = 25;
    private static final int EMR_LOOKUP_COST = 1;

    private final WorkspaceAccessService workspaceAccessService;
    private final RecipientRepository recipientRepository;
    private final RecipientSourceLinkRepository linkRepository;
    private final IntegrationService integrationService;
    private final RecipientImportService importService;
    private final LookupUsageService lookupUsageService;

    public RecipientSearchResponse search(User user, String publicWorkspaceId, RecipientSearchRequest request) {
        Workspace workspace = workspaceAccessService.requireMember(user.getId(), publicWorkspaceId).workspace();
        IntegrationService.EmrAccess emr = integrationService.emrAccess(workspace);
        LookupUsage lookups = workspace.getPlan().allowsIntegrations() ? lookupUsageService.current(workspace) : null;

        List<Recipient> saved = savedMatches(workspace.getId(), request);
        boolean emrAvailable = request.hasName() && emr.usable()
                && lookups != null && lookups.remaining() >= EMR_LOOKUP_COST;

        if (request.searchEmr()) {
            if (!request.hasName()) {
                throw new BusinessException(ErrorCode.RECIPIENT_SEARCH_NAME_REQUIRED);
            }
            if (!emr.usable()) {
                throw new BusinessException(emr.blocker());
            }
        } else if (!saved.isEmpty() || !emrAvailable) {
            log.info("DEBUG recipient search: SAVED path, savedCount={}, emrAvailable={}, searchEmr={} -> Cobalt NOT called",
                    saved.size(), emrAvailable, request.searchEmr());
            return new RecipientSearchResponse(toMatches(saved), Source.SAVED, emrAvailable, null, false, lookups);
        }
        log.info("DEBUG recipient search: EMR path, savedCount={}, searchEmr={} -> calling Cobalt",
                saved.size(), request.searchEmr());
        LookupUsage after = lookupUsageService.consume(workspace.getId(), EMR_LOOKUP_COST);
        IntegrationConnection connection = emr.connection();
        ProviderPatientPage page = integrationService.searchPatients(connection,
                new PatientQuery(request.firstName(), request.lastName(), request.dob(), MAX_MATCHES));
        List<RecipientImportService.Imported> imported = importWithRetry(workspace.getId(), connection, page,
                user.getId());

        List<Match> matches = imported.stream()
                .map(i -> match(i.recipient(), i.patient().sourceId()))
                .toList();
        boolean refine = page.totalCount() > page.patients().size();
        return new RecipientSearchResponse(matches, Source.EMR, after.remaining() >= EMR_LOOKUP_COST,
                page.totalCount(), refine, after);
    }

    private List<Recipient> savedMatches(UUID workspaceId, RecipientSearchRequest request) {
        return recipientRepository.searchSaved(workspaceId, orEmpty(request.firstName()),
                orEmpty(request.lastName()), orEmpty(request.email()), request.dob(), PageRequest.of(0, MAX_MATCHES));
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    private List<RecipientImportService.Imported> importWithRetry(UUID workspaceId, IntegrationConnection connection,
                                                                  ProviderPatientPage page, UUID userId) {
        try {
            return importService.importPatients(workspaceId, connection, page.patients(), userId);
        } catch (DataIntegrityViolationException e) {
            log.info("Concurrent import for connection {}; retrying once", connection.getId());
            return importService.importPatients(workspaceId, connection, page.patients(), userId);
        }
    }

    private List<Match> toMatches(List<Recipient> recipients) {
        if (recipients.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> sourceIds = linkRepository
                .findByRecipientIdInAndActiveTrue(recipients.stream().map(Recipient::getId).toList()).stream()
                .filter(l -> sourceId(l) != null)
                .collect(Collectors.toMap(RecipientSourceLink::getRecipientId, RecipientSearchService::sourceId,
                        (a, b) -> a));
        return recipients.stream().map(r -> match(r, sourceIds.get(r.getId()))).toList();
    }

    private static String sourceId(RecipientSourceLink link) {
        Map<String, Object> fields = link.getSourceFields();
        if (fields == null) {
            return null;
        }
        Object id = fields.get("mrn") != null ? fields.get("mrn") : fields.get("ehrId");
        return id == null ? null : id.toString();
    }

    private static Match match(Recipient r, String sourceId) {
        return new Match(r.getId().toString(), r.getFirstName(), r.getLastName(), r.getDob(), r.getEmail(),
                r.getPhoneNumber(), sourceId, r.getOrigin());
    }
}
