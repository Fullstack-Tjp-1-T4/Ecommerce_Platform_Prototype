package com.shop.global.customs;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.interfaces.RSAPrivateCrtKey;
import java.util.Base64;
import javax.crypto.Cipher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 개인통관고유부호 원문 읽기 (통관 제출처럼 원문이 꼭 필요할 때만, Order.revealCustomsCode에서 사용).
 * 개인키(CUSTOMS_CODE_PRIVATE_KEY)가 있어야 한다. 오류 메시지에 키·원문·암호문을 넣지 않는다.
 * 예전 "v1:"(AES) 값은 아직 읽지 않는다.
 */
@Component
@RequiredArgsConstructor
public class CustomsCodeDecryptor {

    private final CustomsCodeKeys keys;

    public String decrypt(String stored) {
        if (stored == null) {
            return null;
        }
        if (!stored.startsWith(CustomsCodeCipher.PREFIX)) {
            throw new IllegalStateException("지원하지 않는 개인통관고유부호 저장 형식입니다. (v2만 읽을 수 있음)");
        }
        RSAPrivateCrtKey privateKey = keys.privateKey().orElseThrow(() -> new IllegalStateException(
                "개인통관고유부호 개인키(CUSTOMS_CODE_PRIVATE_KEY)가 없어 원문을 읽을 수 없습니다."));
        String plain;
        try {
            Cipher cipher = Cipher.getInstance(CustomsCodeKeys.TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, privateKey, CustomsCodeKeys.OAEP_SHA256);
            byte[] encrypted = Base64.getDecoder().decode(stored.substring(CustomsCodeCipher.PREFIX.length()));
            plain = new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("개인통관고유부호 복호화에 실패했습니다: " + e.getClass().getSimpleName());
        }
        if (!CustomsCodes.isValid(plain)) {
            throw new IllegalStateException("복호화한 개인통관고유부호의 형식이 올바르지 않습니다.");
        }
        return plain;
    }
}
