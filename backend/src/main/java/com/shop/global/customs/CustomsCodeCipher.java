package com.shop.global.customs;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * 개인통관고유부호 AES-256-GCM 암호화.
 * 암호화할 때마다 랜덤 IV(12바이트)를 만들고, 저장값은 "v1:" + Base64(IV + 암호문 + 태그(16바이트)).
 * 같은 값도 매번 암호문이 달라진다. null은 그대로 null.
 *
 * 서버 시작 때 키를 검사한다: Base64 32바이트가 아니면 시작 실패,
 * 운영(prod)에서 개발·테스트용 공개 키(app.customs-code.non-production-keys)를 쓰면 시작 실패.
 * 오류 메시지에 키나 원문·암호문을 넣지 않는다.
 */
@Component
public class CustomsCodeCipher {

    static final String PREFIX = "v1:";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public CustomsCodeCipher(CustomsCodeProperties properties, Environment environment) {
        byte[] keyBytes = decodeKey(properties.encryptionKey());
        if (environment.acceptsProfiles(Profiles.of("prod")) && isNonProductionKey(keyBytes, properties)) {
            throw new IllegalStateException("운영(prod)에서 개발·테스트용 개인통관고유부호 암호화 키를 쓸 수 없습니다."
                    + " CUSTOMS_CODE_ENCRYPTION_KEY에 새 키를 넣어 주세요.");
        }
        this.key = new SecretKeySpec(keyBytes, "AES");
    }

    public String encrypt(String plain) {
        if (plain == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
            return PREFIX + Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("개인통관고유부호 암호화에 실패했습니다.", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null) {
            return null;
        }
        if (!stored.startsWith(PREFIX)) {
            throw new IllegalStateException("알 수 없는 개인통관고유부호 저장 형식입니다.");
        }
        try {
            byte[] data = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            if (data.length <= IV_BYTES) {
                throw new IllegalStateException("개인통관고유부호 암호문 길이가 올바르지 않습니다.");
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES));
            return new String(cipher.doFinal(data, IV_BYTES, data.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // 원인 예외 메시지에도 값이 없도록 클래스 이름만 남긴다
            throw new IllegalStateException("개인통관고유부호 복호화에 실패했습니다: " + e.getClass().getSimpleName());
        }
    }

    private static byte[] decodeKey(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            throw new IllegalStateException("개인통관고유부호 암호화 키(CUSTOMS_CODE_ENCRYPTION_KEY)가 비어 있습니다.");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded.strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("개인통관고유부호 암호화 키(CUSTOMS_CODE_ENCRYPTION_KEY)가 Base64 형식이 아닙니다.");
        }
        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException("개인통관고유부호 암호화 키(CUSTOMS_CODE_ENCRYPTION_KEY)는 32바이트(Base64)여야 합니다.");
        }
        return bytes;
    }

    private static boolean isNonProductionKey(byte[] keyBytes, CustomsCodeProperties properties) {
        for (String other : properties.nonProductionKeys()) {
            try {
                if (other != null && !other.isBlank()
                        && MessageDigest.isEqual(keyBytes, Base64.getDecoder().decode(other.strip()))) {
                    return true;
                }
            } catch (IllegalArgumentException ignored) {
                // 형식이 틀린 공개 키 항목은 비교 대상이 아니다
            }
        }
        return false;
    }
}
