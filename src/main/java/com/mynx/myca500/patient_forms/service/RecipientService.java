package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.FormLinkResponse;
import com.mynx.myca500.patient_forms.dto.Paginated;
import com.mynx.myca500.patient_forms.dto.request.RecipientDetails;
import com.mynx.myca500.patient_forms.dto.request.SendFormToRecipientRequest;
import com.mynx.myca500.patient_forms.dto.response.RecipientResponse;
import com.mynx.myca500.patient_forms.dto.response.SendFormResponse;
import com.mynx.myca500.patient_forms.entity.Recipient;
import com.mynx.myca500.patient_forms.entity.User;
import com.mynx.myca500.patient_forms.exception.BusinessException;
import com.mynx.myca500.patient_forms.exception.ErrorCode;
import com.mynx.myca500.patient_forms.model.WorkspaceAccess;
import com.mynx.myca500.patient_forms.repository.RecipientRepository;
import com.mynx.myca500.patient_forms.repository.WorkspaceRepository;
import com.mynx.myca500.patient_forms.util.EmailUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RecipientService {

    private final RecipientRepository recipientRepository;
    private final WorkspaceAccessService workspaceAccessService;
    private final FormAssignmentService formAssignmentService;
    private final Clock clock;
    private final WorkspaceRepository workspaceRepository;
    private final TransactionTemplate tx;


    public SendFormResponse sendForm(User user, String publicWorkspaceId, SendFormToRecipientRequest request,
                                     String sentBy) {
        WorkspaceAccess access = workspaceAccessService.requireMember(user.getId(), publicWorkspaceId);
        UUID workspaceId = access.workspace().getId();
        Recipient recipient = request.recipientId() != null
                ? usePicked(workspaceId, user.getId(), request.recipientId(), request.recipient())
                : upsert(workspaceId, user.getId(), request.recipient());
        FormLinkResponse link = formAssignmentService.createLinkForWorkspace(workspaceId,
                request.templateId(), recipient.getId().toString(), recipient.getEmail(),
                request.expiresInHours(), sentBy);
        recipientRepository.markSent(recipient.getId(), clock.instant());
        return new SendFormResponse(link.sentFormId(), recipient.getId().toString(), link.templateVersion(),
                link.expiresAt(), link.emailMessageId(), link.link());
    }

    @Transactional(readOnly = true)
    public RecipientResponse get(User user, String publicWorkspaceId, String recipientId) {
        WorkspaceAccess access = workspaceAccessService.requireMember(user.getId(), publicWorkspaceId);
        Recipient recipient = parseId(recipientId)
                .flatMap(id -> recipientRepository.findByIdAndWorkspaceId(id, access.workspace().getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.RECIPIENT_NOT_FOUND));
        return RecipientResponse.from(recipient, publicWorkspaceId);
    }

    @Transactional(readOnly = true)
    public Paginated<RecipientResponse> list(User user, String publicWorkspaceId, String firstName, String lastName,
                                             String email, int page, int size) {
        WorkspaceAccess access = workspaceAccessService.requireMember(user.getId(), publicWorkspaceId);
        PageRequest pageable = PageRequest.of(
                Math.max(page - 1, 0),
                Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        Page<Recipient> result = recipientRepository.findListed(
                access.workspace().getId(), filter(firstName), filter(lastName), filter(email), pageable);
        List<RecipientResponse> items = result.getContent().stream()
                .map(r -> RecipientResponse.from(r, publicWorkspaceId)).toList();
        return Paginated.of(result, items);
    }

    private static String filter(String value) {
        return value == null ? "" : value.trim();
    }


    Recipient usePicked(UUID workspaceId, UUID userId, UUID recipientId, RecipientDetails details) {
        Recipient picked = recipientRepository.findByIdAndWorkspaceId(recipientId, workspaceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RECIPIENT_NOT_FOUND));
        String email = normalizeOptional(details.email());
        if (email != null && picked.getEmail() != null && !picked.getEmail().equals(email)) {
            return upsert(workspaceId, userId, details);
        }
        boolean changed = applyOptionalFields(picked, details);
        if (email != null && picked.getEmail() == null) {
            Optional<Recipient> sameIdentity = recipientRepository.findIdentity(workspaceId, email,
                    picked.getFirstName(), picked.getLastName());
            if (sameIdentity.isPresent()) {
                return sameIdentity.get();
            }
            picked.setEmail(email);
            changed = true;
        }
        if (!changed) {
            return picked;
        }
        try {
            return recipientRepository.saveAndFlush(picked);
        } catch (DataIntegrityViolationException e) {
            return recipientRepository.findIdentity(workspaceId, picked.getEmail(), picked.getFirstName(),
                    picked.getLastName()).orElseThrow(() -> e);
        }
    }

    Recipient upsert(UUID workspaceId, UUID userId, RecipientDetails details) {
        String email = normalizeOptional(details.email());
        String firstName = details.firstName().trim();
        String lastName = details.lastName().trim();

        if (email == null) {
            // No unique index covers recipients without an email, so creation is serialized per workspace.
            return tx.execute(status -> {
                workspaceRepository.lockById(workspaceId);
                return recipientRepository.findByNameAndDob(workspaceId, firstName, lastName, details.dob())
                        .stream().findFirst()
                        .map(r -> update(r, details))
                        .orElseGet(() -> create(workspaceId, userId, firstName, lastName, null, details));
            });
        }

        Optional<Recipient> existing = recipientRepository.findIdentity(workspaceId, email, firstName, lastName);
        if (existing.isPresent()) {
            return update(existing.get(), details);
        }
        if (details.dob() != null) {
            Optional<Recipient> withoutEmail = recipientRepository
                    .findByNameAndDob(workspaceId, firstName, lastName, details.dob()).stream()
                    .filter(r -> r.getEmail() == null)
                    .findFirst();
            if (withoutEmail.isPresent()) {
                Recipient r = withoutEmail.get();
                r.setEmail(email);
                applyOptionalFields(r, details);
                return recipientRepository.save(r);
            }
        }

        try {
            return create(workspaceId, userId, firstName, lastName, email, details);
        } catch (DataIntegrityViolationException e) {
            return recipientRepository.findIdentity(workspaceId, email, firstName, lastName).orElseThrow(() -> e);
        }
    }

    private Recipient update(Recipient r, RecipientDetails details) {
        return applyOptionalFields(r, details) ? recipientRepository.save(r) : r;
    }

    private Recipient create(UUID workspaceId, UUID userId, String firstName, String lastName, String email,
                             RecipientDetails details) {
        Recipient r = new Recipient();
        r.setWorkspaceId(workspaceId);
        r.setFirstName(firstName);
        r.setLastName(lastName);
        r.setEmail(email);
        applyOptionalFields(r, details);
        r.setCreatedBy(userId);
        return recipientRepository.saveAndFlush(r);
    }

    private static String normalizeOptional(String email) {
        return email == null ? null : EmailUtil.normalize(email);
    }

    private static boolean applyOptionalFields(Recipient r, RecipientDetails d) {
        boolean changed = false;
        if (d.phoneNumber() != null && !d.phoneNumber().equals(r.getPhoneNumber())) {
            r.setPhoneNumber(d.phoneNumber());
            changed = true;
        }
        if (d.address() != null && !d.address().equals(r.getAddress())) {
            r.setAddress(d.address());
            changed = true;
        }
        if (d.dob() != null && !Objects.equals(d.dob(), r.getDob())) {
            r.setDob(d.dob());
            changed = true;
        }
        return changed;
    }

    static Optional<UUID> parseId(String id) {
        try {
            return Optional.of(UUID.fromString(id));
        } catch (IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }
}
