package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.entity.IntegrationConnection;
import com.mynx.myca500.patient_forms.entity.Recipient;
import com.mynx.myca500.patient_forms.entity.RecipientSourceLink;
import com.mynx.myca500.patient_forms.enums.RecipientOrigin;
import com.mynx.myca500.patient_forms.integration.ProviderPatient;
import com.mynx.myca500.patient_forms.repository.RecipientRepository;
import com.mynx.myca500.patient_forms.repository.RecipientSourceLinkRepository;
import com.mynx.myca500.patient_forms.util.EmailUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecipientImportService {

    private final RecipientRepository recipientRepository;
    private final RecipientSourceLinkRepository linkRepository;

    public record Imported(Recipient recipient, ProviderPatient patient) {
    }


    @Transactional
    public List<Imported> importPatients(UUID workspaceId, IntegrationConnection connection,
                                         List<ProviderPatient> patients, UUID importedBy) {
        Map<String, ProviderPatient> byExternalId = new LinkedHashMap<>();
        for (ProviderPatient p : patients) {
            if (p.firstName() != null && p.lastName() != null) {
                byExternalId.putIfAbsent(p.externalId(), p);
            }
        }
        if (byExternalId.isEmpty()) {
            return List.of();
        }

        Map<String, RecipientSourceLink> links = linkRepository
                .findByConnectionIdAndExternalIdIn(connection.getId(), byExternalId.keySet()).stream()
                .collect(Collectors.toMap(RecipientSourceLink::getExternalId, Function.identity()));
        Map<UUID, Recipient> linked = recipientRepository
                .findAllById(links.values().stream().map(RecipientSourceLink::getRecipientId).toList()).stream()
                .collect(Collectors.toMap(Recipient::getId, Function.identity()));

        Map<String, Recipient> createdByIdentity = new HashMap<>();
        List<Recipient> toSave = new ArrayList<>();
        List<RecipientSourceLink> linksToSave = new ArrayList<>();
        List<Imported> result = new ArrayList<>();

        for (ProviderPatient p : byExternalId.values()) {
            RecipientSourceLink link = links.get(p.externalId());
            Recipient recipient = link != null ? linked.get(link.getRecipientId()) : null;
            if (recipient != null) {
                refresh(recipient, p, workspaceId);
                link.setSourceFields(p.sourceFields());
                link.setActive(true);
                link.setDeactivatedAt(null);
            } else {
                recipient = findOrCreate(workspaceId, p, importedBy, createdByIdentity);
                if (link == null) {
                    link = newLink(workspaceId, connection, p);
                    links.put(p.externalId(), link);
                }
                link.setSourceFields(p.sourceFields());

            }
            if (!toSave.contains(recipient)) {
                toSave.add(recipient);
            }
            linksToSave.add(link);
            result.add(new Imported(recipient, p));
        }

        recipientRepository.saveAll(toSave);
        for (Imported i : result) {
            log.info("DEBUG import: recipientId={} origin={} incomingDobPresent={} savedDobPresent={}",
                    i.recipient().getId(), i.recipient().getOrigin(),
                    i.patient().dob() != null, i.recipient().getDob() != null);
        }
        for (int i = 0; i < result.size(); i++) {
            RecipientSourceLink link = linksToSave.get(i);
            if (link.getRecipientId() == null) {
                link.setRecipientId(result.get(i).recipient().getId());
            }
        }
        linkRepository.saveAll(linksToSave);
        return result;
    }

    private Recipient findOrCreate(UUID workspaceId, ProviderPatient p, UUID importedBy,
                                   Map<String, Recipient> createdByIdentity) {
        String email = normalizedEmail(p);
        String firstName = truncate(p.firstName(), 100);
        String lastName = truncate(p.lastName(), 100);
        if (email != null) {
            String key = email + '\n' + firstName.toLowerCase(Locale.ROOT) + '\n' + lastName.toLowerCase(Locale.ROOT);
            Recipient same = createdByIdentity.get(key);
            if (same == null) {
                same = recipientRepository.findIdentity(workspaceId, email, firstName, lastName).orElse(null);
            }
            if (same != null) {
                fillMissing(same, p);
                createdByIdentity.put(key, same);
                return same;
            }
        }
        Recipient r = new Recipient();
        r.setWorkspaceId(workspaceId);
        r.setOrigin(RecipientOrigin.IMPORTED);
        r.setFirstName(firstName);
        r.setLastName(lastName);
        r.setEmail(email);
        r.setCreatedBy(importedBy);
        fillMissing(r, p);
        if (email != null) {
            createdByIdentity.put(email + '\n' + firstName.toLowerCase(Locale.ROOT) + '\n'
                    + lastName.toLowerCase(Locale.ROOT), r);
        }
        return r;
    }

    private void refresh(Recipient r, ProviderPatient p, UUID workspaceId) {
        if (r.getOrigin() == RecipientOrigin.IMPORTED) {
            r.setFirstName(truncate(p.firstName(), 100));
            r.setLastName(truncate(p.lastName(), 100));
            setIfPresent(p.dob(), r::setDob);
            setIfPresent(truncate(p.bestPhone(), 25), r::setPhoneNumber);
            setIfPresent(truncate(p.formattedAddress(), 500), r::setAddress);
        } else {
            fillMissing(r, p);
        }
        String email = normalizedEmail(p);
        if (r.getEmail() == null && email != null && recipientRepository
                .findIdentity(workspaceId, email, r.getFirstName(), r.getLastName())
                .filter(other -> !Objects.equals(other.getId(), r.getId())).isEmpty()) {
            r.setEmail(email);
        }
    }

    private static void fillMissing(Recipient r, ProviderPatient p) {
        if (r.getDob() == null) {
            r.setDob(p.dob());
        }
        if (r.getPhoneNumber() == null) {
            r.setPhoneNumber(truncate(p.bestPhone(), 25));
        }
        if (r.getAddress() == null) {
            r.setAddress(truncate(p.formattedAddress(), 500));
        }
    }

    private static RecipientSourceLink newLink(UUID workspaceId, IntegrationConnection connection, ProviderPatient p) {
        RecipientSourceLink link = new RecipientSourceLink();
        link.setWorkspaceId(workspaceId);
        link.setConnectionId(connection.getId());
        link.setProduct(connection.getProduct());
        link.setExternalId(p.externalId());
        link.setActive(true);
        return link;
    }

    private static String normalizedEmail(ProviderPatient p) {
        String email = p.email();
        if (email == null || email.isBlank() || email.length() > 320 || !email.contains("@")) {
            return null;
        }
        return EmailUtil.normalize(email);
    }

    private static <T> void setIfPresent(T value, Consumer<T> setter) {
        if (value != null) {
            setter.accept(value);
        }
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
