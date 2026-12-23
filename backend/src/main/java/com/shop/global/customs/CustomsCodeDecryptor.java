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
 * 개인키(CUSTOMS_CODE_PRIVATE_KEY)가 있어야 한다. "v2:" 형식만 읽는다.
 * 오류 메시지에는 주문 id만 넣고 키·원문·암호문은 넣지 않는다.
 */
@Component
@RequiredArgsConstructor
public class CustomsCodeDecryptor {

    private final CustomsCodeKeys keys;

    public String decrypt(Long orderId, String stored) {
        if (stored == null) {
            return null;
        }
        if (!stored.startsWith(CustomsCodeCipher.PREFIX)) {
            throw failure(orderId, "지원하지 않는 저장 형식입니다. (v2만 읽을 수 있음)");
        }
        RSAPrivateCrtKey privateKey = keys.privateKey().orElseThrow(() -> failure(orderId,
                "개인키(CUSTOMS_CODE_PRIVATE_KEY)가 없어 원문을 읽을 수 없습니다."));
        String plain;
        try {
            Cipher cipher = Cipher.getInstance(CustomsCodeKeys.TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, privateKey, CustomsCodeKeys.OAEP_SHA256);
            byte[] encrypted = Base64.getDecoder().decode(stored.substring(CustomsCodeCipher.PREFIX.length()));
            plain = new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw failure(orderId, "복호화에 실패했습니다: " + e.getClass().getSimpleName());
        }
        if (!CustomsCodes.isValid(plain)) {
            throw failure(orderId, "복호화한 값의 형식이 올바르지 않습니다.");
        }
        return plain;
    }

    private static IllegalStateException failure(Long orderId, String reason) {
        return new IllegalStateException("개인통관고유부호를 읽지 못했습니다. 주문 id=" + orderId + ": " + reason);
    }
}
