package com.shop.global.customs;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 개인통관고유부호 암호화 설정 (app.customs-code).
 *
 * @param encryptionKey     AES-256 키 (Base64, 32바이트). 운영은 환경변수 CUSTOMS_CODE_ENCRYPTION_KEY 필수
 * @param nonProductionKeys 개발·테스트용으로 저장소에 공개된 키. 운영(prod)에서 이 키를 쓰면 서버 시작을 거부한다
 */
@ConfigurationProperties("app.customs-code")
public record CustomsCodeProperties(
        String encryptionKey,
        @DefaultValue List<String> nonProductionKeys) {

    @Override
    public String toString() {
        return "CustomsCodeProperties[encryptionKey=****, nonProductionKeys=" + nonProductionKeys.size() + "개]";
    }
}
