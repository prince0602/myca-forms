package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.entity.Recipient;
import com.mynx.myca500.patient_forms.entity.RecipientSourceLink;
import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.enums.RecipientOrigin;
import com.mynx.myca500.patient_forms.integration.ProviderPatient;
import com.mynx.myca500.patient_forms.repository.RecipientRepository;
import com.mynx.myca500.patient_forms.repository.RecipientSourceLinkRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipientImportServiceTest {

    RecipientRepository recipients = mock(RecipientRepository.class);
    RecipientSourceLinkRepository links = mock(RecipientSourceLinkRepository.class);
    RecipientImportService service = new RecipientImportService(recipients, links);

    UUID workspaceId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    IntegrationConnection connection = new IntegrationConnection();

    @BeforeEach
    void setUp() {
        connection.setId(UUID.randomUUID());
        connection.setProduct(IntegrationProduct.ATHENAHEALTH);
        when(links.findByConnectionIdAndExternalIdIn(eq(connection.getId()), anyCollection())).thenReturn(List.of());
        when(recipients.findAllById(anyList())).thenReturn(List.of());
        when(recipients.findIdentity(any(), anyString(), anyString(), anyString())).thenReturn(Optional.empty());
        when(recipients.saveAll(anyList())).thenAnswer(inv -> {
            List<Recipient> saved = inv.getArgument(0);
            saved.forEach(r -> { if (r.getId() == null) r.setId(UUID.randomUUID()); });
            return saved;
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void newPatientBecomesImportedRecipientWithLink() {
        List<RecipientImportService.Imported> result = service.importPatients(workspaceId, connection,
                List.of(patient("p1", "Jane", "Doe", null)), userId);

        Recipient r = result.get(0).recipient();
        assertThat(r.getOrigin()).isEqualTo(RecipientOrigin.IMPORTED);
        assertThat(r.getEmail()).isNull();
        assertThat(r.getDob()).isEqualTo(LocalDate.of(1980, 1, 15));
        assertThat(r.getPhoneNumber()).isEqualTo("(555) 123-4567");
        assertThat(r.getCreatedBy()).isEqualTo(userId);

        ArgumentCaptor<List<RecipientSourceLink>> saved = ArgumentCaptor.forClass(List.class);
        verify(links).saveAll(saved.capture());
        RecipientSourceLink link = saved.getValue().get(0);
        assertThat(link.getRecipientId()).isEqualTo(r.getId());
        assertThat(link.getExternalId()).isEqualTo("p1");
        assertThat(link.getProduct()).isEqualTo(IntegrationProduct.ATHENAHEALTH);
        assertThat(link.isActive()).isTrue();
        assertThat(link.getSourceFields()).containsEntry("mrn", "MRN-p1");
    }

    @Test
    void returnedAgainUpdatesTheSameRecipient() {
        Recipient existing = new Recipient();
        existing.setId(UUID.randomUUID());
        existing.setOrigin(RecipientOrigin.IMPORTED);
        existing.setFirstName("Jane");
        existing.setLastName("Doe");
        existing.setEmail("kept@example.com");
        RecipientSourceLink link = new RecipientSourceLink();
        link.setRecipientId(existing.getId());
        link.setExternalId("p1");
        link.setActive(false);
        when(links.findByConnectionIdAndExternalIdIn(eq(connection.getId()), anyCollection())).thenReturn(List.of(link));
        when(recipients.findAllById(anyList())).thenReturn(List.of(existing));

        List<RecipientImportService.Imported> result = service.importPatients(workspaceId, connection,
                List.of(patient("p1", "Janet", "Doe", "new@example.com")), userId);

        assertThat(result.get(0).recipient()).isSameAs(existing);
        assertThat(existing.getFirstName()).isEqualTo("Janet");
        assertThat(existing.getEmail()).isEqualTo("kept@example.com");
        assertThat(link.isActive()).isTrue();
    }

    @Test
    void sameEmailAndNameLinksExistingManualRecipient() {
        Recipient manual = new Recipient();
        manual.setId(UUID.randomUUID());
        manual.setOrigin(RecipientOrigin.MANUAL);
        manual.setFirstName("Jane");
        manual.setLastName("Doe");
        manual.setEmail("jane@example.com");
        manual.setPhoneNumber("+1 555 999 0000");
        when(recipients.findIdentity(workspaceId, "jane@example.com", "Jane", "Doe")).thenReturn(Optional.of(manual));

        List<RecipientImportService.Imported> result = service.importPatients(workspaceId, connection,
                List.of(patient("p1", "Jane", "Doe", "Jane@Example.com")), userId);

        assertThat(result.get(0).recipient()).isSameAs(manual);
        assertThat(manual.getOrigin()).isEqualTo(RecipientOrigin.MANUAL);
        assertThat(manual.getPhoneNumber()).isEqualTo("+1 555 999 0000");
        assertThat(manual.getDob()).isEqualTo(LocalDate.of(1980, 1, 15));
    }

    @Test
    void patientsWithoutNamesAreSkipped() {
        assertThat(service.importPatients(workspaceId, connection,
                List.of(patient("p1", null, "Doe", null)), userId)).isEmpty();
    }

    static ProviderPatient patient(String id, String first, String last, String email) {
        return new ProviderPatient(id, "ehr-" + id, "MRN-" + id, first, null, last, LocalDate.of(1980, 1, 15),
                "female", email, "(555) 123-4567", null, null, null, "1 Main St", "LA", "CA", "90001", "active", null);
    }
}
