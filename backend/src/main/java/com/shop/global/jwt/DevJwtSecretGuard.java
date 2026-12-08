package com.shop.global.jwt;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 배포(prod) 프로필에서 공개된 개발용 JWT 키로 서버가 뜨지 않게 막는다.
 * backend/.env.example의 JWT_SECRET은 GitHub에 공개돼 있어서, 그 키로 배포하면 누구나 토큰을 위조할 수 있다.
 *
 * 키 원문은 코드에 쓰지 않고 SHA-256 해시만 비교한다. 에러 메시지에도 키 값을 넣지 않는다.
 * .env.example의 JWT_SECRET을 바꾸면 아래 해시도 새 값의 해시로 바꾼다.
 * (계산: Git Bash에서 backend 폴더에서
 *  grep '^JWT_SECRET=' .env.example | cut -d= -f2- | tr -d '\r\n' | sha256sum)
 * DevJwtSecretGuardTest가 .env.example과 해시가 맞는지 확인한다.
 */
@Component
@Profile("prod")
public class DevJwtSecretGuard {

    /** .env.example에 공개된 개발용 JWT_SECRET의 SHA-256 (16진수) */
    static final Set<String> PUBLIC_DEV_SECRET_HASHES = Set.of(
            "b8b12014499b36384a01b86bc4f32d50bf66bee742e007987be6bf7b536dc6ac");

    public DevJwtSecretGuard(JwtProperties properties) {
        String secret = properties.secret();
        if (secret != null && PUBLIC_DEV_SECRET_HASHES.contains(sha256(secret.trim()))) {
            throw new IllegalStateException(
                    "JWT_SECRET이 .env.example에 공개된 개발용 키와 같습니다. 배포(prod)에서는 쓸 수 없습니다. "
                            + "새 키를 만들어 배포 서버 환경변수에 넣으세요. (backend/README \"배포 전 체크리스트\")");
        }
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", e);
        }
    }
}
