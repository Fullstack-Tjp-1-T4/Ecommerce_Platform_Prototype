package com.shop.global.customs;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import javax.crypto.Cipher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 개인통관고유부호 암호화 (RSA-OAEP SHA-256, 공개키만 사용). 저장값은 "v2:" + Base64(암호문).
 * OAEP가 매번 랜덤 값을 섞으므로 같은 값도 암호문이 달라진다. 복호화는 CustomsCodeDecryptor에서만 한다.
 */
@Component
@RequiredArgsConstructor
public class CustomsCodeCipher {

    static final String PREFIX = "v2:";

    private final CustomsCodeKeys keys;

    /** 정규화·형식 검사가 끝난 원문 → 저장할 암호문과 마스킹 값. null(입력 안 함)은 그대로 null */
    public EncryptedCustomsCode encrypt(String plain) {
        if (plain == null) {
            return null;
        }
        try {
            Cipher cipher = Cipher.getInstance(CustomsCodeKeys.TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, keys.publicKey(), CustomsCodeKeys.OAEP_SHA256);
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return new EncryptedCustomsCode(PREFIX + Base64.getEncoder().encodeToString(encrypted),
                    CustomsCodes.mask(plain));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("개인통관고유부호 암호화에 실패했습니다: " + e.getClass().getSimpleName());
        }
    }
}
