package com.shop.global.customs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** 개인통관고유부호 AES-256-GCM 암호화·키 검사·마스킹 단위 테스트 (가짜 값만 사용) */
class CustomsCodeCipherTest {

    private static final String CODE = "P123456789012";
    private static final String KEY = key((byte) 1);
    private static final String PUBLIC_KEY = key((byte) 2);

    private static String key(byte seed) {
        byte[] bytes = new byte[32];
        java.util.Arrays.fill(bytes, seed);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static CustomsCodeCipher cipher(String key, String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return new CustomsCodeCipher(new CustomsCodeProperties(key, List.of(PUBLIC_KEY)), environment);
    }

    @Test
    void encryptsWithPrefixAndDecryptsBack() {
        CustomsCodeCipher cipher = cipher(KEY);
        String stored = cipher.encrypt(CODE);

        assertThat(stored).startsWith("v1:").doesNotContain(CODE).doesNotContain("123456789012");
        // IV 12 + 암호문 13 + 태그 16 = 41바이트 → Base64 56자 + "v1:" = 59자 (컬럼 255자 안)
        assertThat(stored).hasSize(59);
        assertThat(cipher.decrypt(stored)).isEqualTo(CODE);
    }

    @Test
    void sameValueEncryptsDifferentlyEachTime() {
        CustomsCodeCipher cipher = cipher(KEY);
        assertThat(cipher.encrypt(CODE)).isNotEqualTo(cipher.encrypt(CODE));
    }

    @Test
    void nullStaysNull() {
        CustomsCodeCipher cipher = cipher(KEY);
        assertThat(cipher.encrypt(null)).isNull();
        assertThat(cipher.decrypt(null)).isNull();
    }

    @Test
    void tamperedOrForeignCiphertextFailsWithoutValueInMessage() {
        CustomsCodeCipher cipher = cipher(KEY);
        String stored = cipher.encrypt(CODE);
        // 암호문 바이트 하나를 뒤집는다 (Base64 끝 문자만 바꾸면 패딩 비트만 바뀌어 같은 바이트가 될 수 있다)
        byte[] bytes = Base64.getDecoder().decode(stored.substring(3));
        bytes[20] ^= 0x01;
        String tampered = "v1:" + Base64.getEncoder().encodeToString(bytes);

        assertThatThrownBy(() -> cipher.decrypt(tampered))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining(stored);
        assertThatThrownBy(() -> cipher(PUBLIC_KEY).decrypt(stored)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cipher.decrypt(CODE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining(CODE);
    }

    @Test
    void rejectsMissingOrWrongLengthKey() {
        assertThatThrownBy(() -> cipher("")).isInstanceOf(IllegalStateException.class).hasMessageContaining("비어 있습니다");
        assertThatThrownBy(() -> cipher(null)).isInstanceOf(IllegalStateException.class);
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> cipher(shortKey)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32바이트").hasMessageNotContaining(shortKey);
        assertThatThrownBy(() -> cipher("not base64 !!")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Base64");
    }

    @Test
    void prodRejectsPublicDevOrTestKey() {
        assertThatThrownBy(() -> cipher(PUBLIC_KEY, "prod"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("운영(prod)")
                .hasMessageNotContaining(PUBLIC_KEY);
        assertThat(cipher(KEY, "prod").decrypt(cipher(KEY, "prod").encrypt(CODE))).isEqualTo(CODE);
        // 개발·테스트에서는 공개 키를 쓸 수 있다
        assertThat(cipher(PUBLIC_KEY, "dev").encrypt(CODE)).startsWith("v1:");
        assertThat(cipher(PUBLIC_KEY).encrypt(CODE)).startsWith("v1:");
    }

    @Test
    void propertiesToStringHidesKey() {
        assertThat(new CustomsCodeProperties(KEY, List.of(PUBLIC_KEY)).toString())
                .doesNotContain(KEY).doesNotContain(PUBLIC_KEY);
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
