package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.request.RecipientSearchRequest;
import com.mynx.myca500.patient_forms.dto.response.RecipientSearchResponse;
import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.entity.Membership;
import com.mynx.myca500.patient_forms.entity.Recipient;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.entity.Workspace;
import com.mynx.myca500.patient_forms.enums.Plan;
import com.mynx.myca500.patient_forms.enums.RecipientOrigin;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.integration.PatientQuery;
import com.mynx.myca500.patient_forms.integration.ProviderPatient;
import com.mynx.myca500.patient_forms.integration.ProviderPatientPage;
import com.mynx.myca500.patient_forms.model.LookupUsage;
import com.mynx.myca500.patient_forms.model.WorkspaceAccess;
import com.mynx.myca500.patient_forms.repository.RecipientRepository;
import com.mynx.myca500.patient_forms.repository.RecipientSourceLinkRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipientSearchServiceTest {

    WorkspaceAccessService access = mock(WorkspaceAccessService.class);
    RecipientRepository recipients = mock(RecipientRepository.class);
    RecipientSourceLinkRepository links = mock(RecipientSourceLinkRepository.class);
    IntegrationService integrations = mock(IntegrationService.class);
    RecipientImportService imports = mock(RecipientImportService.class);
    LookupUsageService lookups = mock(LookupUsageService.class);
    RecipientSearchService service = new RecipientSearchService(access, recipients, links, integrations, imports,
            lookups);

    User user = new User();
    Workspace ws = new Workspace();
    IntegrationConnection connection = new IntegrationConnection();

    @BeforeEach
    void setUp() {
        user.setId(UUID.randomUUID());
        ws.setId(UUID.randomUUID());
        ws.setPublicId("K7M2QX");
        ws.setPlan(Plan.PRO);
        connection.setId(UUID.randomUUID());
        when(access.requireMember(user.getId(), "K7M2QX")).thenReturn(new WorkspaceAccess(ws, new Membership()));
        when(integrations.emrAccess(ws)).thenReturn(new IntegrationService.EmrAccess(connection, null));
        when(lookups.current(ws)).thenReturn(LookupUsage.of(10, 3_000, 80));
        when(lookups.consume(ws.getId(), 1)).thenReturn(LookupUsage.of(11, 3_000, 80));
        when(links.findByRecipientIdInAndActiveTrue(anyList())).thenReturn(List.of());
    }

    @Test
    void savedMatchSkipsTheEmr() {
        when(recipients.searchSaved(eq(ws.getId()), eq("John"), eq("Smith"), eq(""), eq(null), any()))
                .thenReturn(List.of(recipient("John", "Smith")));

        RecipientSearchResponse r = service.search(user, "K7M2QX", new RecipientSearchRequest("John", "Smith", null, null, false));

        assertThat(r.source()).isEqualTo(RecipientSearchResponse.Source.SAVED);
        assertThat(r.matches()).hasSize(1);
        assertThat(r.emrSearchAvailable()).isTrue();
        verify(lookups, never()).consume(any(), anyInt());
        verify(integrations, never()).searchPatients(any(), any());
    }

    @Test
    void noSavedMatchSearchesEmrAndCountsOneLookup() {
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of());
        ProviderPatient p = RecipientImportServiceTest.patient("p1", "John", "Smith", null);
        when(integrations.searchPatients(eq(connection), any(PatientQuery.class)))
                .thenReturn(new ProviderPatientPage(List.of(p), 30, false));
        Recipient imported = recipient("John", "Smith");
        when(imports.importPatients(ws.getId(), connection, List.of(p), user.getId()))
                .thenReturn(List.of(new RecipientImportService.Imported(imported, p)));

        RecipientSearchResponse r = service.search(user, "K7M2QX", new RecipientSearchRequest("John", "Smith", null, null, false));

        assertThat(r.source()).isEqualTo(RecipientSearchResponse.Source.EMR);
        assertThat(r.matches()).singleElement().satisfies(m -> {
            assertThat(m.recipientId()).isEqualTo(imported.getId().toString());
            assertThat(m.sourceId()).isEqualTo("MRN-p1");
        });
        assertThat(r.emrTotalCount()).isEqualTo(30);
        assertThat(r.refineWithDob()).isTrue();
        assertThat(r.lookups().used()).isEqualTo(11);
        verify(lookups).consume(ws.getId(), 1);
    }

    @Test
    void searchEmrButtonQueriesEmrEvenWithSavedMatches() {
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of(recipient("John", "Smith")));
        when(integrations.searchPatients(eq(connection), any())).thenReturn(new ProviderPatientPage(List.of(), 0, false));
        when(imports.importPatients(any(), any(), anyList(), any())).thenReturn(List.of());

        RecipientSearchResponse r = service.search(user, "K7M2QX",
                new RecipientSearchRequest("John", "Smith", null, LocalDate.of(1980, 1, 15), true));

        assertThat(r.source()).isEqualTo(RecipientSearchResponse.Source.EMR);
        assertThat(r.matches()).isEmpty();
        verify(integrations).searchPatients(connection, new PatientQuery("John", "Smith", LocalDate.of(1980, 1, 15), 25));
    }

    @Test
    void noConnectionReturnsSavedOnlyWithoutError() {
        when(integrations.emrAccess(ws)).thenReturn(new IntegrationService.EmrAccess(null, ErrorCode.INTEGRATION_NOT_CONNECTED));
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        RecipientSearchResponse r = service.search(user, "K7M2QX", new RecipientSearchRequest("A", "B", null, null, false));

        assertThat(r.matches()).isEmpty();
        assertThat(r.emrSearchAvailable()).isFalse();
        verify(lookups, never()).consume(any(), anyInt());
    }

    @Test
    void searchEmrButtonWithoutConnectionFailsWithReason() {
        when(integrations.emrAccess(ws)).thenReturn(new IntegrationService.EmrAccess(null, ErrorCode.INTEGRATION_NEEDS_ATTENTION));
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.search(user, "K7M2QX", new RecipientSearchRequest("A", "B", null, null, true)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTEGRATION_NEEDS_ATTENTION));
    }

    @Test
    void capReachedDoesNotSearchAutomatically() {
        when(lookups.current(ws)).thenReturn(LookupUsage.of(3_000, 3_000, 80));
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        RecipientSearchResponse r = service.search(user, "K7M2QX", new RecipientSearchRequest("A", "B", null, null, false));

        assertThat(r.emrSearchAvailable()).isFalse();
        assertThat(r.lookups().blocked()).isTrue();
        verify(integrations, never()).searchPatients(any(), any());
    }

    @Test
    void dobIsPassedToTheSavedSearch() {
        LocalDate dob = LocalDate.of(1990, 5, 5);
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of(recipient("John", "Smith")));

        service.search(user, "K7M2QX", new RecipientSearchRequest("John", "Smith", null, dob, false));

        verify(recipients).searchSaved(eq(ws.getId()), eq("John"), eq("Smith"), eq(""), eq(dob), any());
    }

    @Test
    void emailOnlySearchesSavedListAndNeverTheEmr() {
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        RecipientSearchResponse r = service.search(user, "K7M2QX",
                new RecipientSearchRequest(null, null, " John@Example.com ", null, false));

        verify(recipients).searchSaved(eq(ws.getId()), eq(""), eq(""), eq("john@example.com"), eq(null), any());
        assertThat(r.source()).isEqualTo(RecipientSearchResponse.Source.SAVED);
        assertThat(r.emrSearchAvailable()).isFalse();
        verify(lookups, never()).consume(any(), anyInt());
        verify(integrations, never()).searchPatients(any(), any());
    }

    @Test
    void partialEmailIsPassedThroughForContainsSearch() {
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        service.search(user, "K7M2QX", new RecipientSearchRequest(null, null, " John ", null, false));

        verify(recipients).searchSaved(eq(ws.getId()), eq(""), eq(""), eq("john"), eq(null), any());
    }

    @Test
    void dobOnlySearchesSavedList() {
        LocalDate dob = LocalDate.of(1980, 1, 15);
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of(recipient("John", "Smith")));

        RecipientSearchResponse r = service.search(user, "K7M2QX", new RecipientSearchRequest(null, null, null, dob, false));

        verify(recipients).searchSaved(eq(ws.getId()), eq(""), eq(""), eq(""), eq(dob), any());
        assertThat(r.matches()).hasSize(1);
        assertThat(r.emrSearchAvailable()).isFalse();
    }

    @Test
    void firstNameOnlyFallsBackToTheEmr() {
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of());
        when(integrations.searchPatients(eq(connection), any())).thenReturn(new ProviderPatientPage(List.of(), 0, false));
        when(imports.importPatients(any(), any(), anyList(), any())).thenReturn(List.of());

        RecipientSearchResponse r = service.search(user, "K7M2QX", new RecipientSearchRequest("John", null, null, null, false));

        assertThat(r.source()).isEqualTo(RecipientSearchResponse.Source.EMR);
        verify(integrations).searchPatients(connection, new PatientQuery("John", null, null, 25));
    }

    @Test
    void searchEmrWithoutAnyNameIsRejected() {
        when(recipients.searchSaved(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.search(user, "K7M2QX",
                new RecipientSearchRequest(null, null, null, LocalDate.of(1980, 1, 15), true)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.RECIPIENT_SEARCH_NAME_REQUIRED));
        verify(integrations, never()).searchPatients(any(), any());
    }

    @Test
    void requestNeedsAtLeastOneCriterion() {
        assertThat(new RecipientSearchRequest(" ", null, "", null, false).isAnyCriterion()).isFalse();
        assertThat(new RecipientSearchRequest(null, "Smith", null, null, false).isAnyCriterion()).isTrue();
    }

    static Recipient recipient(String first, String last) {
        Recipient r = new Recipient();
        r.setId(UUID.randomUUID());
        r.setFirstName(first);
        r.setLastName(last);
        r.setOrigin(RecipientOrigin.IMPORTED);
        return r;
    }
}
