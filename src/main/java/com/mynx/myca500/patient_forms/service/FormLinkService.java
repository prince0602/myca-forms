package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.entity.FormLink;
import com.mynx.myca500.patient_forms.exception.FormLinkException;
import com.mynx.myca500.patient_forms.exception.FormLinkException.Code;
import com.mynx.myca500.patient_forms.repository.FormLinkRepository;
import com.mynx.myca500.patient_forms.integration.AccessTokenCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FormLinkService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final FormLinkRepository repo;
    private final ObjectProvider<AccessTokenCipher> cipher;

    @Value("${app.environment-url}")
    private String environmentUrl;

    public String create(UUID sentFormId, Instant expiresAt) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        FormLink link = new FormLink();
        link.setTokenHash(hash(token));
        AccessTokenCipher c = cipher.getIfAvailable();
        link.setTokenEncrypted(c == null ? null : c.encrypt(token));
        link.setSentFormId(sentFormId);
        link.setExpiresAt(expiresAt);
        repo.save(link);
        return token;
    }

    public String fillUrl(String token) {
        return environmentUrl + "/forms/fill?token=" + token;
    }

    /** Current (latest, not revoked) link per sent form. Forms whose token cannot be recovered are left out. */
    public Map<UUID, String> currentUrls(Collection<UUID> sentFormIds) {
        AccessTokenCipher c = cipher.getIfAvailable();
        if (c == null || sentFormIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, FormLink> latest = new HashMap<>();
        repo.findBySentFormIdInAndRevokedAtIsNullOrderByCreatedAtAsc(sentFormIds)
                .forEach(link -> latest.put(link.getSentFormId(), link));

        Map<UUID, String> urls = new HashMap<>();
        latest.forEach((sentFormId, link) -> {
            if (link.getTokenEncrypted() == null) return;
            try {
                urls.put(sentFormId, fillUrl(c.decrypt(link.getTokenEncrypted())));
            } catch (IllegalStateException e) {
                log.warn("Could not decrypt token of form link {}", link.getId());
            }
        });
        return urls;
    }


    public String replace(UUID sentFormId, Instant expiresAt, Instant now) {
        repo.revokeAll(sentFormId, now);
        return create(sentFormId, expiresAt);
    }


    public long countResendsSince(UUID sentFormId, Instant since) {
        return Math.min(repo.countBySentFormIdAndCreatedAtAfter(sentFormId, since),
                repo.countBySentFormId(sentFormId) - 1);
    }

    public FormLink validate(String token) {
                FormLink link = findUsable(token);
                link.setLastAccessedAt(Instant.now());
                return repo.save(link);
           }



    public FormLink findUsable(String token) {
        if (token == null || token.isBlank()) throw new FormLinkException(Code.LINK_INVALID);

        FormLink link = repo.findByTokenHash(hash(token))
                .orElseThrow(() -> new FormLinkException(Code.LINK_INVALID));

        if (link.getRevokedAt() != null) throw new FormLinkException(Code.LINK_REVOKED);
        if (link.getExpiresAt() != null && !Instant.now().isBefore(link.getExpiresAt())) {
            throw new FormLinkException(Code.LINK_EXPIRED);
        }

        return link;
    }

    public boolean markUsed(UUID linkId, Instant now) {
                return repo.markUsed(linkId, now) == 1;
            }


    private static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

}
