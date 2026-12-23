package com.shop.global.customs;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * 개인통관고유부호 RSA 키. 서버 시작 때 검사하고, 아래 경우에는 시작을 거부한다.
 * - 공개키가 없거나 형식이 틀리거나 2048비트보다 짧음
 * - 개인키가 있는데 형식이 틀리거나 공개키와 짝이 아님
 * - 운영(prod)에서 저장소에 공개된 개발·테스트용 키쌍을 씀
 * 개인키는 없어도 된다 (운영 권장). 이때는 원문 읽기(CustomsCodeDecryptor)만 실패한다.
 * 오류 메시지에는 환경변수 이름만 넣고 키 값·원인 예외는 넣지 않는다.
 */
@Slf4j
@Component
public class CustomsCodeKeys {

    static final String TRANSFORMATION = "RSA/ECB/OAEPPadding";
    /** Java 기본값은 MGF1에 SHA-1을 쓰므로 OAEP·MGF1 둘 다 SHA-256으로 지정한다 */
    static final OAEPParameterSpec OAEP_SHA256 = new OAEPParameterSpec(
            "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);

    private static final int MIN_KEY_BITS = 2048;
    private static final String PUBLIC_KEY_NAME = "개인통관고유부호 공개키(CUSTOMS_CODE_PUBLIC_KEY)";
    private static final String PRIVATE_KEY_NAME = "개인통관고유부호 개인키(CUSTOMS_CODE_PRIVATE_KEY)";

    private final RSAPublicKey publicKey;
    private final RSAPrivateCrtKey privateKey;

    public CustomsCodeKeys(CustomsCodeProperties properties, Environment environment) {
        this.publicKey = parsePublicKey(properties.publicKey(), PUBLIC_KEY_NAME);
        if (publicKey.getModulus().bitLength() < MIN_KEY_BITS) {
            throw new IllegalStateException(PUBLIC_KEY_NAME + "는 " + MIN_KEY_BITS + "비트 이상이어야 합니다.");
        }
        this.privateKey = isBlank(properties.privateKey()) ? null : parsePrivateKey(properties.privateKey());
        // 짝이 맞는지 확인하므로 아래 공개키 비교만으로 개인키까지 걸러진다
        if (privateKey != null && !isSameKey(publicKey, privateKey.getModulus(), privateKey.getPublicExponent())) {
            throw new IllegalStateException(PRIVATE_KEY_NAME + "가 공개키(CUSTOMS_CODE_PUBLIC_KEY)와 짝이 맞지 않습니다.");
        }
        if (environment.acceptsProfiles(Profiles.of("prod")) && isNonProductionKey(properties)) {
            throw new IllegalStateException("운영(prod)에서 개발·테스트용 개인통관고유부호 키를 쓸 수 없습니다."
                    + " CUSTOMS_CODE_PUBLIC_KEY에 운영용 공개키를 넣어 주세요.");
        }
        log.info("[개인통관고유부호] 공개키 지문(SHA-256) {}, 개인키 {}", fingerprint(), privateKey == null ? "없음" : "있음");
    }

    RSAPublicKey publicKey() {
        return publicKey;
    }

    Optional<RSAPrivateCrtKey> privateKey() {
        return Optional.ofNullable(privateKey);
    }

    /** 보관 중인 키와 비교하는 용도. 공개키(DER)의 SHA-256이라 로그에 남겨도 된다 */
    private String fingerprint() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(publicKey.getEncoded());
            return HexFormat.ofDelimiter(":").formatHex(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("공개키 지문 계산에 실패했습니다: " + e.getClass().getSimpleName());
        }
    }

    private boolean isNonProductionKey(CustomsCodeProperties properties) {
        return properties.nonProductionPublicKeys().stream()
                .filter(key -> !isBlank(key))
                .map(key -> parsePublicKey(key, "app.customs-code.non-production-public-keys 항목"))
                .anyMatch(key -> isSameKey(publicKey, key.getModulus(), key.getPublicExponent()));
    }

    private static boolean isSameKey(RSAPublicKey key, BigInteger modulus, BigInteger exponent) {
        return key.getModulus().equals(modulus) && key.getPublicExponent().equals(exponent);
    }

    private static RSAPublicKey parsePublicKey(String encoded, String name) {
        if (isBlank(encoded)) {
            throw new IllegalStateException(name + "가 비어 있습니다.");
        }
        try {
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(decode(encoded)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException(name + " 형식이 올바르지 않습니다. RSA 공개키(X.509 DER)를 Base64 한 줄로 넣어 주세요.");
        }
    }

    private static RSAPrivateCrtKey parsePrivateKey(String encoded) {
        try {
            return (RSAPrivateCrtKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(decode(encoded)));
        } catch (GeneralSecurityException | IllegalArgumentException | ClassCastException e) {
            throw new IllegalStateException(PRIVATE_KEY_NAME
                    + " 형식이 올바르지 않습니다. RSA 개인키(PKCS#8 DER)를 Base64 한 줄로 넣어 주세요.");
        }
    }

    private static byte[] decode(String encoded) {
        return Base64.getDecoder().decode(encoded.strip());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
