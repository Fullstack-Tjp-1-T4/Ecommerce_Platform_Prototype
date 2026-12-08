package com.shop.domain.payment.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.function.Supplier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 토스페이먼츠 결제 API 호출 (RestClient). 빈 등록은 TossPaymentsConfig에서 한다.
 * - 인증: 시크릿 키 뒤에 ':'를 붙여 Base64로 인코딩한 Basic 인증
 * - 승인·취소에는 Idempotency-Key 헤더를 붙여서, 같은 요청을 다시 보내도 토스에서 한 번만 처리되게 한다.
 * - 토스가 에러를 돌려주면 본문 {code, message}를 읽어 TossPaymentsException으로 바꾼다.
 */
public class TossPaymentsClient {

    private static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

    private final RestClient restClient;
    private final TossPaymentsProperties properties;
    private final ObjectMapper objectMapper;

    public TossPaymentsClient(RestClient.Builder restClientBuilder, TossPaymentsProperties properties,
                              ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClientBuilder
                .baseUrl(properties.baseUrl())
                .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
                    throw toException(response.getStatusCode(), response.getBody().readAllBytes());
                })
                .build();
    }

    /** 결제 승인 POST /v1/payments/confirm (결제창 successUrl로 받은 paymentKey·orderId·amount) */
    public TossPaymentResponse confirm(String paymentKey, String orderId, long amount, String idempotencyKey) {
        return post("/v1/payments/confirm", new TossConfirmRequest(paymentKey, orderId, amount), idempotencyKey);
    }

    /** 결제 취소 POST /v1/payments/{paymentKey}/cancel. cancelAmount가 null이면 남은 금액 전부 취소 */
    public TossPaymentResponse cancel(String paymentKey, String cancelReason, Long cancelAmount,
                                      String idempotencyKey) {
        return post("/v1/payments/{paymentKey}/cancel", new TossCancelRequest(cancelReason, cancelAmount),
                idempotencyKey, paymentKey);
    }

    /** 결제 조회 GET /v1/payments/{paymentKey} (토스 쪽 결제 상태를 직접 확인할 때) */
    public TossPaymentResponse getPayment(String paymentKey) {
        return call(() -> restClient.get()
                .uri("/v1/payments/{paymentKey}", paymentKey)
                .headers(this::authorize)
                .retrieve()
                .body(TossPaymentResponse.class));
    }

    private TossPaymentResponse post(String uri, Object body, String idempotencyKey, Object... uriVariables) {
        return call(() -> restClient.post()
                .uri(uri, uriVariables)
                .headers(headers -> {
                    authorize(headers);
                    if (idempotencyKey != null) {
                        headers.set(IDEMPOTENCY_KEY_HEADER, idempotencyKey);
                    }
                })
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(TossPaymentResponse.class));
    }

    private TossPaymentResponse call(Supplier<TossPaymentResponse> request) {
        if (!properties.hasSecretKey()) {
            throw new TossPaymentsException(0, "SECRET_KEY_NOT_SET",
                    "토스 시크릿 키(TOSS_SECRET_KEY)가 설정되지 않았습니다. backend/.env를 확인해 주세요.", false);
        }
        TossPaymentResponse response;
        try {
            response = request.get();
        } catch (RestClientException e) {
            // 연결 실패·타임아웃·응답 해석 실패: 토스에서 처리됐는지 알 수 없다
            throw new TossPaymentsException(0, "NETWORK_ERROR", "토스페이먼츠와 통신하지 못했습니다: " + e.getMessage(),
                    true);
        }
        if (response == null) {
            throw new TossPaymentsException(0, "EMPTY_RESPONSE", "토스페이먼츠 응답이 비어 있습니다.", true);
        }
        return response;
    }

    /** 시크릿 키 뒤에 ':'를 붙여 Base64로 인코딩한 Basic 인증 (비밀번호 자리는 비움) */
    private void authorize(HttpHeaders headers) {
        headers.setBasicAuth(properties.secretKey(), "");
    }

    /** 토스 에러 응답 {code, message}를 예외로 바꾼다. 5xx는 처리 여부를 알 수 없는 오류로 본다. */
    private TossPaymentsException toException(HttpStatusCode status, byte[] body) {
        String code = "HTTP_" + status.value();
        String message = "토스페이먼츠 오류 (HTTP " + status.value() + ")";
        try {
            TossErrorResponse error = objectMapper.readValue(body, TossErrorResponse.class);
            if (error.code() != null) {
                code = error.code();
            }
            if (error.message() != null) {
                message = error.message();
            }
        } catch (IOException | RuntimeException e) {
            // 본문이 JSON이 아니면 HTTP 상태만 쓴다
        }
        return new TossPaymentsException(status.value(), code, message, status.is5xxServerError());
    }
}
