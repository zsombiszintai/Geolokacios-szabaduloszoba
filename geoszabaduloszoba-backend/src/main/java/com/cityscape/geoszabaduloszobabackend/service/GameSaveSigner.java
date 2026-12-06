package com.cityscape.geoszabaduloszobabackend.service;

import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

@Component
class GameSaveSigner {
    private static final String ALGORITHM = "HmacSHA256";
    private final SecretKeySpec key;

    GameSaveSigner(@Value("${GAME_SAVE_SIGNING_KEY:}") String configuredKey) {
        byte[] bytes;
        if (configuredKey.isBlank()) {
            bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            LoggerFactory.getLogger(GameSaveSigner.class).warn(
                    "GAME_SAVE_SIGNING_KEY is unset; game save signatures are valid only for this process.");
        } else {
            bytes = Base64.getDecoder().decode(configuredKey);
            if (bytes.length < 32) {
                throw new IllegalArgumentException("GAME_SAVE_SIGNING_KEY must encode at least 32 bytes.");
            }
        }
        key = new SecretKeySpec(bytes, ALGORITHM);
    }

    String sign(String snapshot) {
        try {
            var mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(snapshot.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not sign game save", exception);
        }
    }
}
