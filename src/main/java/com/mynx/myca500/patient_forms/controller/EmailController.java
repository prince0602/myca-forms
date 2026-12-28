package com.mynx.myca500.patient_forms.controller;

import com.mynx.myca500.patient_forms.dto.EmailDto;
import com.mynx.myca500.patient_forms.dto.EmailSentResponse;
import com.mynx.myca500.patient_forms.dto.FormLinkResponse;
import com.mynx.myca500.patient_forms.dto.SendFormLinkDto;
import com.mynx.myca500.patient_forms.service.CurrentUserService;
import com.mynx.myca500.patient_forms.service.EmailService;
import com.mynx.myca500.patient_forms.service.FormAssignmentService;
import com.mynx.myca500.patient_forms.service.WorkspaceAccessService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@CrossOrigin(origins = "*")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/emails")
@RequiredArgsConstructor
public class EmailController {

    private final EmailService emailService;
    private final FormAssignmentService formAssignmentService;
    private final CurrentUserService currentUserService;
    private final WorkspaceAccessService workspaceAccessService;

    @PostMapping("/send")
    public EmailSentResponse send(@AuthenticationPrincipal Jwt jwt,
                                  @PathVariable String workspaceId,
                                  @Valid @RequestBody EmailDto request) {
        workspaceAccessService.requireMember(currentUserService.resolve(jwt).getId(), workspaceId);
        return emailService.send(request);
    }

    @PostMapping("/send-form-link")
    public EmailSentResponse sendFormLink(@AuthenticationPrincipal Jwt jwt,
                                          @PathVariable String workspaceId,
                                          @Valid @RequestBody SendFormLinkDto request) {
        UUID userId = currentUserService.resolve(jwt).getId();
        UUID ws = workspaceAccessService.requireMember(userId, workspaceId).workspace().getId();
        String email = formAssignmentService.resolveRecipientEmail(ws, request.patientId(), request.email());
        FormLinkResponse created = formAssignmentService.createLink(ws, request.templateId(), request.patientId(),
                email, request.expiresInHours(), jwt.getSubject());
        return new EmailSentResponse(created.emailMessageId());
    }

}
