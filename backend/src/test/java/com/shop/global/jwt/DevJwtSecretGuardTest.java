package com.shop.global.jwt;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * prod 프로필 + 공개된 개발용 JWT 키면 시작 실패.
 * 개발용 키 원문을 테스트 코드에 쓰지 않으려고 backend/.env.example에서 읽어 온다. (Gradle 테스트는 backend 폴더에서 실행)
 */
class DevJwtSecretGuardTest {

    private static final String OTHER_SECRET = "another-secret-only-for-this-test-0123456789";

    @Test
    @DisplayName(".env.example의 개발용 키 해시가 코드의 해시 목록에 있다 (키를 바꾸면 해시도 바꿔야 함)")
    void hashMatchesEnvExample() throws IOException {
        assertThat(DevJwtSecretGuard.PUBLIC_DEV_SECRET_HASHES).contains(DevJwtSecretGuard.sha256(devSecret()));
    }

    @Test
    @DisplayName("prod + 개발용 키: 시작 실패, 메시지에 키 값은 없다")
    void prodWithDevSecretFails() throws IOException {
        String devSecret = devSecret();
        runner(devSecret, "prod").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .rootCause()
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("공개된 개발용 키")
                    .message().doesNotContain(devSecret);
        });
    }

    @Test
    @DisplayName("prod + 앞뒤 공백이 붙은 개발용 키도 실패")
    void prodWithPaddedDevSecretFails() throws IOException {
        runner("  " + devSecret() + " ", "prod").run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("prod + 다른 키: 정상 시작")
    void prodWithOtherSecretStarts() {
        runner(OTHER_SECRET, "prod").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(DevJwtSecretGuard.class);
        });
    }

    @Test
    @DisplayName("기본 프로필(로컬 개발)은 개발용 키여도 영향 없음")
    void defaultProfileUnaffected() throws IOException {
        runner(devSecret()).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(DevJwtSecretGuard.class);
        });
    }

    private static ApplicationContextRunner runner(String secret, String... profiles) {
        return new ApplicationContextRunner()
                .withInitializer(context -> context.getEnvironment().setActiveProfiles(profiles))
                .withBean(JwtProperties.class,
                        () -> new JwtProperties(secret, Duration.ofMinutes(15), Duration.ofMinutes(30), Duration.ofDays(7)))
                .withUserConfiguration(GuardConfig.class);
    }

    /** @Profile이 적용되도록 컴포넌트 스캔과 같은 방식(@Import)으로 등록 */
    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    @org.springframework.context.annotation.Import(DevJwtSecretGuard.class)
    static class GuardConfig {
    }

    private static String devSecret() throws IOException {
        return Files.readAllLines(Path.of(".env.example"), StandardCharsets.UTF_8).stream()
                .filter(line -> line.startsWith("JWT_SECRET="))
                .map(line -> line.substring("JWT_SECRET=".length()).trim())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(".env.example에 JWT_SECRET 줄이 없습니다."));
    }
}
