package com.shop.domain.payment.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** 토스 API 호출 형식 확인 (실제 토스 서버 대신 MockRestServiceServer. 키는 가짜 값) */
class TossPaymentsClientTest {

    private static final String SECRET_KEY = "dummy-secret-key";
    private static final String BASE_URL = "https://api.tosspayments.com";

    private MockRestServiceServer server;
    private TossPaymentsClient client;

    @BeforeEach
    void setUp() {
        client = createClient(SECRET_KEY);
    }

    @Test
    @DisplayName("승인: POST /v1/payments/confirm, Basic 인증(시크릿 키 + ':'), Idempotency-Key, 본문 {paymentKey, orderId, amount}")
    void confirm() {
        String basic = "Basic " + Base64.getEncoder()
                .encodeToString((SECRET_KEY + ":").getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo(BASE_URL + "/v1/payments/confirm"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, basic))
                .andExpect(header("Idempotency-Key", "confirm-ORD1"))
                .andExpect(content().json("{\"paymentKey\":\"pk-1\",\"orderId\":\"ORD1\",\"amount\":23000}"))
                .andRespond(withSuccess("""
                        {"paymentKey":"pk-1","orderId":"ORD1","orderName":"에어팟 맥스","status":"DONE",
                         "method":"카드","totalAmount":23000,"balanceAmount":23000,
                         "requestedAt":"2026-12-07T10:00:00+09:00","approvedAt":"2026-12-07T10:00:05+09:00",
                         "card":{"number":"1234********"}}
                        """, MediaType.APPLICATION_JSON));

        TossPaymentResponse response = client.confirm("pk-1", "ORD1", 23_000, "confirm-ORD1");

        assertThat(response.isDone()).isTrue();
        assertThat(response.method()).isEqualTo("카드");
        assertThat(response.totalAmount()).isEqualTo(23_000L);
        assertThat(response.approvedAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-12-07T10:00:05+09:00").toInstant());
        server.verify();
    }

    @Test
    @DisplayName("4xx 응답: 토스 에러 {code, message}를 예외로 바꾼다. 처리 결과가 확실하므로 unknownResult=false")
    void clientError() {
        server.expect(requestTo(BASE_URL + "/v1/payments/confirm"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"REJECT_CARD_PAYMENT\",\"message\":\"한도초과 혹은 잔액부족으로 결제에 실패했습니다.\"}"));

        assertThatThrownBy(() -> client.confirm("pk-1", "ORD1", 1_000, "confirm-ORD1"))
                .isInstanceOfSatisfying(TossPaymentsException.class, e -> {
                    assertThat(e.getHttpStatus()).isEqualTo(400);
                    assertThat(e.getCode()).isEqualTo("REJECT_CARD_PAYMENT");
                    assertThat(e.getMessage()).contains("한도초과");
                    assertThat(e.isUnknownResult()).isFalse();
                });
    }

    @Test
    @DisplayName("5xx 응답: 처리됐는지 알 수 없는 오류(unknownResult=true). 본문이 JSON이 아니면 HTTP 상태를 코드로 쓴다")
    void serverError() {
        server.expect(requestTo(BASE_URL + "/v1/payments/confirm")).andRespond(withServerError());

        assertThatThrownBy(() -> client.confirm("pk-1", "ORD1", 1_000, "confirm-ORD1"))
                .isInstanceOfSatisfying(TossPaymentsException.class, e -> {
                    assertThat(e.getHttpStatus()).isEqualTo(500);
                    assertThat(e.getCode()).isEqualTo("HTTP_500");
                    assertThat(e.isUnknownResult()).isTrue();
                    assertThat(e.getMessage()).isEqualTo(TossPaymentsClient.SERVER_ERROR_MESSAGE);
                });
    }

    @Test
    @DisplayName("통신 실패(타임아웃): NETWORK_ERROR, unknownResult=true. 메시지에 토스 URL·paymentKey가 없다")
    void networkErrorHidesInternals() {
        server.expect(requestTo(BASE_URL + "/v1/payments/pk-secret-1/cancel"))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThatThrownBy(() -> client.cancel("pk-secret-1", "단순 변심", null, "cancel-order-1"))
                .isInstanceOfSatisfying(TossPaymentsException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("NETWORK_ERROR");
                    assertThat(e.isUnknownResult()).isTrue();
                    assertThat(e.getMessage()).isEqualTo(TossPaymentsClient.NETWORK_ERROR_MESSAGE)
                            .doesNotContain("pk-secret-1", "tosspayments.com", "/v1/");
                });
    }

    @Test
    @DisplayName("결제 조회: GET /v1/payments/{paymentKey}, Basic 인증, 응답의 orderId를 읽는다")
    void getPayment() {
        server.expect(requestTo(BASE_URL + "/v1/payments/pk-1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"paymentKey":"pk-1","orderId":"ORD1","status":"DONE","totalAmount":23000}
                        """, MediaType.APPLICATION_JSON));

        TossPaymentResponse response = client.getPayment("pk-1");

        assertThat(response.orderId()).isEqualTo("ORD1");
        assertThat(response.isDone()).isTrue();
        server.verify();
    }

    @Test
    @DisplayName("orderId로 결제 조회: GET /v1/payments/orders/{orderId}. 승인된 결제가 없으면 404 NOT_FOUND_PAYMENT")
    void getPaymentByOrderId() {
        server.expect(requestTo(BASE_URL + "/v1/payments/orders/ORD1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"paymentKey":"pk-1","orderId":"ORD1","status":"DONE","totalAmount":23000}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE_URL + "/v1/payments/orders/ORD2"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"NOT_FOUND_PAYMENT\",\"message\":\"존재하지 않는 결제 정보 입니다.\"}"));

        assertThat(client.getPaymentByOrderId("ORD1").paymentKey()).isEqualTo("pk-1");
        assertThatThrownBy(() -> client.getPaymentByOrderId("ORD2"))
                .isInstanceOfSatisfying(TossPaymentsException.class, e -> {
                    assertThat(e.getHttpStatus()).isEqualTo(404);
                    assertThat(e.getCode()).isEqualTo(TossPaymentsClient.NOT_FOUND_PAYMENT);
                    assertThat(e.isUnknownResult()).isFalse();
                });
        server.verify();
    }

    @Test
    @DisplayName("로그용 원인 설명: 가장 안쪽 예외의 종류와 이유만 남기고, paymentKey는 가린다")
    void describeCauseMasksPaymentKey() {
        RuntimeException e = new RuntimeException("I/O error on POST request for \"" + BASE_URL
                + "/v1/payments/pk-secret-1/cancel\"", new SocketTimeoutException("timeout pk-secret-1"));

        assertThat(TossPaymentsClient.describeCause(e, "pk-secret-1"))
                .isEqualTo("SocketTimeoutException: timeout ****");
    }

    @Test
    @DisplayName("전액 취소: POST /v1/payments/{paymentKey}/cancel, cancelAmount가 null이면 본문에서 빠진다")
    void cancelAll() {
        server.expect(requestTo(BASE_URL + "/v1/payments/pk-1/cancel"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Idempotency-Key", "compensate-ORD1"))
                .andExpect(jsonPath("$.cancelReason").value("주문 처리 실패로 자동 취소"))
                .andExpect(jsonPath("$.cancelAmount").doesNotExist())
                .andRespond(withSuccess("{\"paymentKey\":\"pk-1\",\"status\":\"CANCELED\",\"balanceAmount\":0}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.cancel("pk-1", "주문 처리 실패로 자동 취소", null, "compensate-ORD1").status())
                .isEqualTo("CANCELED");
        server.verify();
    }

    @Test
    @DisplayName("부분 취소: cancelAmount를 보낸다")
    void cancelPartial() {
        server.expect(requestTo(BASE_URL + "/v1/payments/pk-1/cancel"))
                .andExpect(header("Idempotency-Key", "refund-item-7"))
                .andExpect(jsonPath("$.cancelAmount").value(13_000))
                .andRespond(withSuccess("{\"paymentKey\":\"pk-1\",\"status\":\"PARTIAL_CANCELED\",\"balanceAmount\":19000}",
                        MediaType.APPLICATION_JSON));

        TossPaymentResponse response = client.cancel("pk-1", "자동 환불", 13_000L, "refund-item-7");

        assertThat(response.status()).isEqualTo("PARTIAL_CANCELED");
        assertThat(response.balanceAmount()).isEqualTo(19_000L);
        server.verify();
    }

    @Test
    @DisplayName("시크릿 키가 비어 있으면 토스를 부르지 않고 SECRET_KEY_NOT_SET")
    void noSecretKey() {
        TossPaymentsClient noKeyClient = createClient(" ");

        assertThatThrownBy(() -> noKeyClient.confirm("pk-1", "ORD1", 1_000, "confirm-ORD1"))
                .isInstanceOfSatisfying(TossPaymentsException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("SECRET_KEY_NOT_SET");
                    assertThat(e.isUnknownResult()).isFalse();
                    // 사용자 응답·payment_log에 들어가는 메시지라 설정 이름을 담지 않는다
                    assertThat(e.getMessage()).isEqualTo(TossPaymentsClient.NOT_CONFIGURED_MESSAGE)
                            .doesNotContain("TOSS_SECRET_KEY", ".env");
                });
        server.verify(); // 요청을 보내지 않았다
    }

    @Test
    @DisplayName("설정값을 로그로 찍어도 시크릿 키는 보이지 않는다")
    void propertiesHideSecretKey() {
        TossPaymentsProperties properties = new TossPaymentsProperties(SECRET_KEY, BASE_URL,
                Duration.ofSeconds(5), Duration.ofSeconds(30));

        assertThat(properties.toString()).doesNotContain(SECRET_KEY).contains("****");
    }

    /** MockRestServiceServer를 먼저 붙인 RestClient.Builder로 클라이언트를 만든다 */
    private TossPaymentsClient createClient(String secretKey) {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        TossPaymentsProperties properties = new TossPaymentsProperties(secretKey, BASE_URL,
                Duration.ofSeconds(5), Duration.ofSeconds(30));
        return new TossPaymentsClient(builder, properties, new ObjectMapper());
    }
}
