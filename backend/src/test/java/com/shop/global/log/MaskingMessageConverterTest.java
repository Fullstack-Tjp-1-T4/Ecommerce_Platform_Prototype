package com.shop.global.log;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.global.exception.GlobalExceptionHandler;
import com.shop.global.response.ApiResponse;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.logging.LoggingInitializationContext;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.env.MockEnvironment;

/** 로그 마스킹: 비밀번호·토큰·이메일·휴대폰 번호·중복 값이 로그 메시지와 스택 트레이스에 그대로 남지 않는다 */
@ExtendWith(OutputCaptureExtension.class)
class MaskingMessageConverterTest {

    /**
     * Spring 컨텍스트 없이 도는 테스트라, 실제 설정(logback-spring.xml, test 프로필)을 Spring LoggingSystem으로 직접 올린다.
     * (그러지 않으면 먼저 실행된 다른 테스트가 설정을 올렸는지에 따라 결과가 달라진다)
     */
    @BeforeAll
    static void initLogback() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        LoggingSystem loggingSystem = LoggingSystem.get(MaskingMessageConverterTest.class.getClassLoader());
        loggingSystem.beforeInitialize();
        loggingSystem.initialize(new LoggingInitializationContext(environment), "classpath:logback-spring.xml", null);
    }

    @Test
    @DisplayName("key=value, JSON, Bearer, JWT 모양을 모두 **** 로 가린다")
    void mask() {
        assertThat(MaskingMessageConverter.mask("login password=Secret123 email=a@test.com"))
                .isEqualTo("login password=**** email=a***@test.com");
        assertThat(MaskingMessageConverter.mask("{\"currentPassword\":\"old1234a\",\"newPassword\":\"new1234a\"}"))
                .isEqualTo("{\"currentPassword\":\"****\",\"newPassword\":\"****\"}");
        assertThat(MaskingMessageConverter.mask("{\"refreshToken\": \"abc.def.ghi\"}"))
                .isEqualTo("{\"refreshToken\": \"****\"}");
        assertThat(MaskingMessageConverter.mask("Authorization: Bearer eyJhbGciOi.eyJzdWIi.sig-1_2"))
                .isEqualTo("Authorization: ****");
        assertThat(MaskingMessageConverter.mask("header=Bearer abc.def"))
                .isEqualTo("header=Bearer ****");
        assertThat(MaskingMessageConverter.mask("token in text eyJhbGciOi.eyJzdWIi.c2ln end"))
                .isEqualTo("token in text **** end");
    }

    @Test
    @DisplayName("이메일은 첫 글자와 도메인만 남기고, 휴대폰 번호는 가운데를, MySQL 중복 오류 값은 전부 가린다")
    void maskPersonalInfo() {
        assertThat(MaskingMessageConverter.mask("가입: kim.minsu+shop@example.co.kr"))
                .isEqualTo("가입: k***@example.co.kr");
        assertThat(MaskingMessageConverter.mask("phone=010-1234-5678, 01198765432"))
                .isEqualTo("phone=010-****-5678, 011****5432");
        assertThat(MaskingMessageConverter.mask(
                "could not execute statement [Duplicate entry '홍길동' for key 'member.UK_nickname']"))
                .isEqualTo("could not execute statement [Duplicate entry '****' for key 'member.UK_nickname']");
        assertThat(MaskingMessageConverter.mask("Duplicate entry 'kim@test.com' for key 'member.UK_email'"))
                .isEqualTo("Duplicate entry '****' for key 'member.UK_email'");
        // 이미 가린 값은 다시 바뀌지 않는다 (코드에서 LogMasking.email로 가린 뒤 출력 단계에서 한 번 더 적용됨)
        assertThat(MaskingMessageConverter.mask("관리자 a***@shop.com")).isEqualTo("관리자 a***@shop.com");
        assertThat(LogMasking.email("admin@shop.com")).isEqualTo("a***@shop.com");
        assertThat(LogMasking.email(null)).isNull();
    }

    @Test
    @DisplayName("주문 번호·시각·금액·URL·클래스 이름 같은 다른 값은 가리지 않는다")
    void keepNonPersonalValues() {
        String message = "자동 환불 완료: orderNumber=ORD20261211100956-4Q5RFZQ5, orderItemId=101, amount=23000 "
                + "at 2026-01-15 10:10:20.145 GET /uploads/products/3/a1b2.png com.shop.domain.order.OrderService";
        assertThat(MaskingMessageConverter.mask(message)).isEqualTo(message);
        assertThat(MaskingMessageConverter.mask("orderId=20101234567890")).isEqualTo("orderId=20101234567890");
    }

    @Test
    @DisplayName("관계없는 메시지는 그대로 둔다")
    void keepNormalMessage() {
        String message = "[REQ] GET /api/members/me";
        assertThat(MaskingMessageConverter.mask(message)).isEqualTo(message);
        assertThat(MaskingMessageConverter.mask("[RES] POST /api/auth/login -> 401 (12ms)"))
                .isEqualTo("[RES] POST /api/auth/login -> 401 (12ms)");
        assertThat(MaskingMessageConverter.mask(null)).isNull();
    }

    @Test
    @DisplayName("실제 로그 출력(logback-spring.xml 패턴)에서도 가려진다")
    void maskedInRealLogOutput(CapturedOutput output) {
        Logger log = LoggerFactory.getLogger("com.shop.test");
        log.info("debug request password={} token={}", "Plain-Secret-1", "tok-value-xyz");

        assertThat(output.getOut()).contains("password=**** token=****")
                .doesNotContain("Plain-Secret-1").doesNotContain("tok-value-xyz");
    }

    @Test
    @DisplayName("스택 트레이스(예외·원인 예외 메시지)도 가리고, 스택 트레이스 형식(예외 이름·at·Caused by)은 그대로다")
    void maskedInStackTrace(CapturedOutput output) {
        Logger log = LoggerFactory.getLogger("com.shop.test");
        RuntimeException cause = new IllegalStateException("Duplicate entry 'lee@test.com' for key 'member.UK_email'");
        log.error("처리 실패", new RuntimeException("회원 010-2222-3333 저장 실패", cause));

        assertThat(output.getOut())
                .contains("처리 실패", "java.lang.RuntimeException: 회원 010-****-3333 저장 실패",
                        "\tat com.shop.global.log.MaskingMessageConverterTest.maskedInStackTrace",
                        "Caused by: java.lang.IllegalStateException: Duplicate entry '****' for key 'member.UK_email'")
                .doesNotContain("lee@test.com", "010-2222-3333");
    }

    @Test
    @DisplayName("처리 안 된 예외(GlobalExceptionHandler 500)의 로그에 입력값이 남지 않고, 응답은 그대로 500 COMMON")
    void unhandledExceptionLogIsMasked(CapturedOutput output) {
        DataIntegrityViolationException e = new DataIntegrityViolationException(
                "could not execute statement [Duplicate entry 'park@test.com' for key 'member.UK_email']",
                new IllegalStateException("Duplicate entry 'park@test.com' for key 'member.UK_email'"));

        ResponseEntity<ApiResponse<Void>> response = new GlobalExceptionHandler().handleException(e);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(output.getOut())
                .contains("[UnhandledException] could not execute statement [Duplicate entry '****' for key 'member.UK_email']")
                .contains("Caused by: java.lang.IllegalStateException")
                .doesNotContain("park@test.com");
    }
}
