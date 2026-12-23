package com.shop.global.customs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.MGF1ParameterSpec;
import java.util.Base64;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;

/** 개인통관고유부호 RSA-OAEP 암호화·키 검사·마스킹 단위 테스트 (키는 실행할 때 만들고, 가짜 값만 사용) */
@ExtendWith(OutputCaptureExtension.class)
class CustomsCodeCipherTest {

    private static final String CODE = "P123456789012";
    private static final Long ORDER_ID = 42L;
    private static final KeyPair PAIR = keyPair(2048);
    private static final KeyPair OTHER = keyPair(2048);
    /** 저장소에 공개된 개발·테스트용 키쌍 역할 */
    private static final KeyPair DEV = keyPair(2048);

    private static KeyPair keyPair(int bits) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(bits);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String pub(KeyPair pair) {
        return Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
    }

    private static String priv(KeyPair pair) {
        return Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
    }

    private static CustomsCodeKeys keys(String publicKey, String privateKey, String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return new CustomsCodeKeys(new CustomsCodeProperties(publicKey, privateKey, List.of(pub(DEV))), environment);
    }

    private static String encrypt(KeyPair pair) {
        return new CustomsCodeCipher(keys(pub(pair), null)).encrypt(CODE).stored();
    }

    private static CustomsCodeDecryptor decryptor(KeyPair pair) {
        return new CustomsCodeDecryptor(keys(pub(pair), priv(pair)));
    }

    @Test
    void encryptsWithPublicKeyOnlyAndDecryptsWithPrivateKey() {
        EncryptedCustomsCode encrypted = new CustomsCodeCipher(keys(pub(PAIR), "")).encrypt(CODE);

        // 256바이트 → Base64 344자 + "v2:" = 347자 (컬럼 1024자 안)
        assertThat(encrypted.stored()).startsWith("v2:").hasSize(347);
        assertThat(encrypted.masked()).isEqualTo("P********9012");
        assertThat(encrypted.toString()).doesNotContain(encrypted.stored()).doesNotContain(CODE);
        assertThat(decryptor(PAIR).decrypt(ORDER_ID, encrypted.stored())).isEqualTo(CODE);
    }

    @Test
    void usesSha256ForBothOaepAndMgf1() throws Exception {
        Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPPadding");
        cipher.init(Cipher.DECRYPT_MODE, PAIR.getPrivate(),
                new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT));
        byte[] plain = cipher.doFinal(Base64.getDecoder().decode(encrypt(PAIR).substring(3)));
        assertThat(new String(plain, StandardCharsets.UTF_8)).isEqualTo(CODE);
    }

    @Test
    void sameValueEncryptsDifferentlyEachTime() {
        assertThat(encrypt(PAIR)).isNotEqualTo(encrypt(PAIR));
    }

    @Test
    void nullStaysNull() {
        assertThat(new CustomsCodeCipher(keys(pub(PAIR), null)).encrypt(null)).isNull();
        assertThat(decryptor(PAIR).decrypt(ORDER_ID, null)).isNull();
    }

    @Test
    void decryptWithoutPrivateKeyFailsClearly() {
        String stored = encrypt(PAIR);
        assertThatThrownBy(() -> new CustomsCodeDecryptor(keys(pub(PAIR), " ")).decrypt(ORDER_ID, stored))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CUSTOMS_CODE_PRIVATE_KEY").hasMessageContaining("없어")
                .hasMessageNotContaining(stored);
    }

    @Test
    void rejectsTamperedOtherKeyAndUnknownFormat() {
        String stored = encrypt(PAIR);
        byte[] bytes = Base64.getDecoder().decode(stored.substring(3));
        bytes[100] ^= 0x01;
        String tampered = "v2:" + Base64.getEncoder().encodeToString(bytes);

        assertDecryptFails(tampered);
        assertDecryptFails(encrypt(OTHER));
        assertDecryptFails("v2:not base64 !!");
        assertDecryptFails("v1:" + "A".repeat(56));
        assertDecryptFails(CODE);
        // 복호화는 되지만 통관부호 형식이 아닌 값
        assertDecryptFails(new CustomsCodeCipher(keys(pub(PAIR), null)).encrypt("SECRET-VALUE").stored());
    }

    private static void assertDecryptFails(String stored) {
        assertThatThrownBy(() -> decryptor(PAIR).decrypt(ORDER_ID, stored))
                .isInstanceOf(IllegalStateException.class)
                .hasNoCause()
                .hasMessageContaining("주문 id=" + ORDER_ID)
                .hasMessageNotContaining(stored).hasMessageNotContaining("SECRET-VALUE");
    }

    @Test
    void rejectsMissingMalformedShortOrMismatchedKeys() {
        assertStartFails("비어 있습니다", null, null);
        assertStartFails("비어 있습니다", " ", null);
        assertStartFails("CUSTOMS_CODE_PUBLIC_KEY", "not base64 !!", null);
        assertStartFails("CUSTOMS_CODE_PUBLIC_KEY", Base64.getEncoder().encodeToString(new byte[32]), null);
        assertStartFails("2048비트", pub(keyPair(1024)), null);
        assertStartFails("CUSTOMS_CODE_PRIVATE_KEY", pub(PAIR), "not base64 !!");
        assertStartFails("CUSTOMS_CODE_PRIVATE_KEY", pub(PAIR), pub(PAIR));
        assertStartFails("짝이 맞지 않습니다", pub(PAIR), priv(OTHER));
    }

    @Test
    void prodRejectsPublishedKeyPair() {
        assertStartFails("운영(prod)", pub(DEV), null, "prod");
        assertStartFails("운영(prod)", pub(DEV), priv(DEV), "prod");
        assertStartFails("짝이 맞지 않습니다", pub(PAIR), priv(DEV), "prod");
        assertThatCode(() -> keys(pub(PAIR), null, "prod")).doesNotThrowAnyException();
        // 개발·테스트에서는 쓸 수 있다
        assertThatCode(() -> keys(pub(DEV), priv(DEV), "dev")).doesNotThrowAnyException();
        assertThatCode(() -> keys(pub(DEV), null)).doesNotThrowAnyException();
    }

    private static void assertStartFails(String message, String publicKey, String privateKey, String... profiles) {
        assertThatThrownBy(() -> keys(publicKey, privateKey, profiles))
                .isInstanceOf(IllegalStateException.class)
                .hasNoCause()
                .hasMessageContaining(message)
                .satisfies(e -> {
                    for (String key : new String[] {publicKey, privateKey}) {
                        if (key != null && !key.isBlank()) {
                            assertThat(e.getMessage()).doesNotContain(key);
                        }
                    }
                });
    }

    @Test
    void logAndToStringHideKeys(CapturedOutput output) {
        keys(pub(PAIR), priv(PAIR));
        assertThat(output.getAll()).doesNotContain(pub(PAIR)).doesNotContain(priv(PAIR));
        assertThat(new CustomsCodeProperties(pub(PAIR), priv(PAIR), List.of(pub(DEV))).toString())
                .doesNotContain(pub(PAIR)).doesNotContain(priv(PAIR)).doesNotContain(pub(DEV));
    }

    @Test
    void normalizeAndMask() {
        assertThat(CustomsCodes.normalize("  p123456789012 ")).isEqualTo(CODE);
        assertThat(CustomsCodes.normalize("   ")).isNull();
        assertThat(CustomsCodes.normalize(null)).isNull();
        assertThat(CustomsCodes.mask(CODE)).isEqualTo("P********9012").hasSize(13).doesNotContain("12345678");
        assertThat(CustomsCodes.mask("ABC")).isEqualTo("****");
        assertThat(CustomsCodes.mask(null)).isNull();
    }
}
