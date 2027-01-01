package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.entity.FormLink;
import com.mynx.myca500.patient_forms.exception.FormLinkException;
import com.mynx.myca500.patient_forms.integration.AccessTokenCipher;
import com.mynx.myca500.patient_forms.repository.FormLinkRepository;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FormLinkServiceTest {

    FormLinkRepository repo = mock(FormLinkRepository.class);
    FormLinkService service = new FormLinkService(repo, noCipher());
    UUID sentFormId = UUID.randomUUID();
    Instant now = Instant.now();

    /** No encryption key configured: links work, their tokens just can't be shown again. */
    @SuppressWarnings("unchecked")
    private static ObjectProvider<AccessTokenCipher> noCipher() {
        return mock(ObjectProvider.class);
    }

    @Test
    void rejectsRevokedLinkEvenBeforeItExpires() {
        FormLink link = new FormLink();
        link.setExpiresAt(now.plusSeconds(3600));
        when(repo.findByTokenHash(anyString())).thenReturn(Optional.of(link));
        assertThat(service.findUsable("token")).isSameAs(link);

        link.setRevokedAt(now);

        assertThatThrownBy(() -> service.findUsable("token")).isInstanceOfSatisfying(FormLinkException.class,
                e -> assertThat(e.getCode()).isEqualTo(FormLinkException.Code.LINK_REVOKED));
    }

    @Test
    void replaceRevokesEarlierLinksBeforeCreatingTheNewOne() {
        assertThat(service.replace(sentFormId, now.plusSeconds(3600), now)).isNotBlank();

        InOrder order = inOrder(repo);
        order.verify(repo).revokeAll(sentFormId, now);
        order.verify(repo).save(any(FormLink.class));
    }

    @Test
    void originalSendIsNotCountedAsAResend() {
        when(repo.countBySentFormIdAndCreatedAtAfter(sentFormId, now)).thenReturn(3L);
        when(repo.countBySentFormId(sentFormId)).thenReturn(3L);
        assertThat(service.countResendsSince(sentFormId, now)).isEqualTo(2);

        when(repo.countBySentFormId(sentFormId)).thenReturn(8L);
        assertThat(service.countResendsSince(sentFormId, now)).isEqualTo(3);
    }
}
