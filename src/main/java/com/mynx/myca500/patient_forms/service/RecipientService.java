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
import com.mynx.myca500.patient_forms.util.EmailUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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


    public SendFormResponse sendForm(User user, String publicWorkspaceId, SendFormToRecipientRequest request,
                                     String sentBy) {
        WorkspaceAccess access = workspaceAccessService.requireMember(user.getId(), publicWorkspaceId);
        UUID workspaceId = access.workspace().getId();
        if (request.recipientId() == null) {
            // Fail before creating a recipient when EMAIL delivery is requested without an address.
            FormAssignmentService.resolveDeliveryMethod(request.deliveryMethod(), request.recipient().email());
        }
        Recipient recipient = request.recipientId() != null
                ? usePicked(workspaceId, user.getId(), request.recipientId(), request.recipient())
                : upsert(workspaceId, user.getId(), request.recipient());
        FormLinkResponse link = formAssignmentService.createLinkForWorkspace(workspaceId,
                request.templateId(), recipient.getId().toString(), recipient.getEmail(),
                request.deliveryMethod(), request.expiresInHours(), sentBy);
        recipientRepository.markSent(recipient.getId(), clock.instant());
        return new SendFormResponse(link.sentFormId(), recipient.getId().toString(), link.templateVersion(),
                link.expiresAt(), link.emailMessageId(), link.link(), link.deliveryMethod());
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
        if (details.email() == null) {
            // A blank email never clears the saved one; without any email the recipient needs a DOB.
            if (picked.getEmail() == null && details.dob() == null && picked.getDob() == null) {
                throw new BusinessException(ErrorCode.RECIPIENT_DOB_REQUIRED);
            }
            return applyOptionalFields(picked, details) ? recipientRepository.saveAndFlush(picked) : picked;
        }
        String email = EmailUtil.normalize(details.email());
        if (picked.getEmail() != null && !picked.getEmail().equals(email)) {
            return upsert(workspaceId, userId, details);
        }
        boolean changed = applyOptionalFields(picked, details);
        if (picked.getEmail() == null) {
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
            return recipientRepository.findIdentity(workspaceId, email, picked.getFirstName(), picked.getLastName())
                    .orElseThrow(() -> e);
        }
    }

    Recipient upsert(UUID workspaceId, UUID userId, RecipientDetails details) {
        if (details.email() == null) {
            return upsertWithoutEmail(workspaceId, userId, details);
        }
        String email = EmailUtil.normalize(details.email());
        String firstName = details.firstName().trim();
        String lastName = details.lastName().trim();

        Optional<Recipient> existing = recipientRepository.findIdentity(workspaceId, email, firstName, lastName);
        if (existing.isPresent()) {
            Recipient r = existing.get();
            return applyOptionalFields(r, details) ? recipientRepository.save(r) : r;
        }

        Recipient r = new Recipient();
        r.setWorkspaceId(workspaceId);
        r.setFirstName(firstName);
        r.setLastName(lastName);
        r.setEmail(email);
        applyOptionalFields(r, details);
        r.setCreatedBy(userId);
        try {
            return recipientRepository.saveAndFlush(r);
        } catch (DataIntegrityViolationException e) {
            return recipientRepository.findIdentity(workspaceId, email, firstName, lastName).orElseThrow(() -> e);
        }
    }

    /**
     * Recipients without email are identified by first name + last name + DOB, so DOB is required.
     */
    private Recipient upsertWithoutEmail(UUID workspaceId, UUID userId, RecipientDetails details) {
        if (details.dob() == null) {
            throw new BusinessException(ErrorCode.RECIPIENT_DOB_REQUIRED);
        }
        String firstName = details.firstName().trim();
        String lastName = details.lastName().trim();

        Optional<Recipient> existing = recipientRepository.findNoEmailIdentity(workspaceId, firstName, lastName,
                details.dob());
        if (existing.isPresent()) {
            Recipient r = existing.get();
            return applyOptionalFields(r, details) ? recipientRepository.save(r) : r;
        }

        Recipient r = new Recipient();
        r.setWorkspaceId(workspaceId);
        r.setFirstName(firstName);
        r.setLastName(lastName);
        applyOptionalFields(r, details);
        r.setCreatedBy(userId);
        return recipientRepository.saveAndFlush(r);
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
