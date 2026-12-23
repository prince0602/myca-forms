package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.entity.FormLink;
import com.mynx.myca500.patient_forms.exception.FormLinkException;
import com.mynx.myca500.patient_forms.exception.FormLinkException.Code;
import com.mynx.myca500.patient_forms.repository.FormLinkRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class FormLinkService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final FormLinkRepository repo;
    private final SecretKeySpec tokenKey;

    public FormLinkService(FormLinkRepository repo, @Value("${forms.link.token-key:}") String tokenKey) {
        this.repo = repo;
        this.tokenKey = tokenKey.isBlank() ? null : parseKey(tokenKey);
    }

    public String create(UUID sentFormId, Instant expiresAt) {
        String token = tokenKey == null ? randomToken() : deriveToken(sentFormId, repo.countBySentFormId(sentFormId));

        FormLink link = new FormLink();
        link.setTokenHash(hash(token));
        link.setSentFormId(sentFormId);
        link.setExpiresAt(expiresAt);
        repo.save(link);
        return token;
    }

    // Only token hashes are stored, so the current token is re-derived from the key to show a link again.
    public Optional<String> recover(UUID sentFormId) {
        long generations = repo.countBySentFormId(sentFormId);
        if (tokenKey == null || generations == 0) {
            return Optional.empty();
        }
        String token = deriveToken(sentFormId, generations - 1);
        return repo.findByTokenHash(hash(token))
                .filter(link -> link.getRevokedAt() == null)
                .map(link -> token);
    }

    public void revokeAll(UUID sentFormId, Instant now) {
        repo.revokeBySentFormId(sentFormId, now);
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

        if (link.getRevokedAt() != null) {
            throw new FormLinkException(Code.LINK_REVOKED);
        }

        if (link.getExpiresAt() != null &&!Instant.now().isBefore(link.getExpiresAt())) {
            throw new FormLinkException(Code.LINK_EXPIRED);
        }

        return link;
    }

    public boolean markUsed(UUID linkId, Instant now) {
                return repo.markUsed(linkId, now) == 1;
            }


    private String deriveToken(UUID sentFormId, long generation) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(tokenKey);
            return encode(mac.doFinal(("form-link:" + sentFormId + ":" + generation)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return encode(bytes);
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static SecretKeySpec parseKey(String base64) {
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("forms.link.token-key must be base64", e);
        }
        if (raw.length != 32) {
            throw new IllegalStateException("forms.link.token-key must decode to 32 bytes");
        }
        return new SecretKeySpec(raw, "HmacSHA256");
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
