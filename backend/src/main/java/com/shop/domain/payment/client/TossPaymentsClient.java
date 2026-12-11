package com.shop.domain.payment.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedExceptionUtils;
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
 * <p>
 * TossPaymentsException의 메시지는 사용자 응답(PAYMENT_003·004)과 payment_log에 그대로 들어간다.
 * 그래서 통신 실패·설정 오류는 토스 URL·paymentKey·설정 이름 없이 정해진 문구만 담고,
 * 원인(예외 종류·이유)은 이 클래스에서 서버 로그로만 남긴다. (토스가 준 에러 메시지는 사용자용 문구라 그대로 쓴다)
 */
@Slf4j
public class TossPaymentsClient {

    private static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

    /** 조회한 결제가 없을 때 토스 에러 코드 (404) */
    public static final String NOT_FOUND_PAYMENT = "NOT_FOUND_PAYMENT";

    static final String NETWORK_ERROR_MESSAGE = "결제 서비스와 통신하지 못했습니다. 잠시 후 다시 시도해 주세요.";
    static final String EMPTY_RESPONSE_MESSAGE = "결제 서비스 응답을 확인하지 못했습니다. 잠시 후 다시 시도해 주세요.";
    static final String NOT_CONFIGURED_MESSAGE = "결제 서비스 설정 오류로 결제를 진행할 수 없습니다. 관리자에게 문의해 주세요.";
    static final String SERVER_ERROR_MESSAGE = "결제 서비스에 일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.";
    static final String CLIENT_ERROR_MESSAGE = "결제 요청을 처리하지 못했습니다.";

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
        return post("승인", paymentKey, "/v1/payments/confirm", new TossConfirmRequest(paymentKey, orderId, amount),
                idempotencyKey);
    }

    /** 결제 취소 POST /v1/payments/{paymentKey}/cancel. cancelAmount가 null이면 남은 금액 전부 취소 */
    public TossPaymentResponse cancel(String paymentKey, String cancelReason, Long cancelAmount,
                                      String idempotencyKey) {
        return post("취소", paymentKey, "/v1/payments/{paymentKey}/cancel",
                new TossCancelRequest(cancelReason, cancelAmount), idempotencyKey, paymentKey);
    }

    /** 결제 조회 GET /v1/payments/{paymentKey} (토스 쪽 결제 상태·주문 번호를 직접 확인할 때) */
    public TossPaymentResponse getPayment(String paymentKey) {
        return call("조회", paymentKey, () -> restClient.get()
                .uri("/v1/payments/{paymentKey}", paymentKey)
                .headers(this::authorize)
                .retrieve()
                .body(TossPaymentResponse.class));
    }

    /**
     * orderId로 결제 조회 GET /v1/payments/orders/{orderId} (승인된 결제만 조회된다).
     * 승인된 결제가 없으면 404 NOT_FOUND_PAYMENT. 토스 문서상 API 개별 연동 키(test_sk·live_sk)로만 부를 수 있다.
     */
    public TossPaymentResponse getPaymentByOrderId(String orderId) {
        return call("주문 번호로 조회", null, () -> restClient.get()
                .uri("/v1/payments/orders/{orderId}", orderId)
                .headers(this::authorize)
                .retrieve()
                .body(TossPaymentResponse.class));
    }

    private TossPaymentResponse post(String operation, String paymentKey, String uri, Object body,
                                     String idempotencyKey, Object... uriVariables) {
        return call(operation, paymentKey, () -> restClient.post()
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

    private TossPaymentResponse call(String operation, String paymentKey, Supplier<TossPaymentResponse> request) {
        if (!properties.hasSecretKey()) {
            log.error("[토스 API] 시크릿 키가 비어 있어 {} 요청을 보내지 않았습니다. 환경 변수 TOSS_SECRET_KEY를 확인하세요.", operation);
            throw new TossPaymentsException(0, "SECRET_KEY_NOT_SET", NOT_CONFIGURED_MESSAGE, false);
        }
        TossPaymentResponse response;
        try {
            response = request.get();
        } catch (RestClientException e) {
            // 연결 실패·타임아웃·응답 해석 실패: 토스에서 처리됐는지 알 수 없다.
            // e.getMessage()에는 요청 URL(취소·조회는 paymentKey 포함)이 들어 있어서 가장 안쪽 원인만 로그로 남긴다
            log.warn("[토스 API] {} 통신 실패: {}", operation, describeCause(e, paymentKey));
            throw new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true);
        }
        if (response == null) {
            log.warn("[토스 API] {} 응답 본문이 비어 있습니다.", operation);
            throw new TossPaymentsException(0, "EMPTY_RESPONSE", EMPTY_RESPONSE_MESSAGE, true);
        }
        return response;
    }

    /** 원인 예외의 종류와 이유. 혹시 paymentKey가 섞여 있으면 가린다. 예: "SocketTimeoutException: Read timed out" */
    static String describeCause(Throwable e, String paymentKey) {
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
        String reason = cause.getMessage() == null ? "" : cause.getMessage();
        if (paymentKey != null && !paymentKey.isBlank()) {
            reason = reason.replace(paymentKey, "****");
        }
        return cause.getClass().getSimpleName() + (reason.isEmpty() ? "" : ": " + reason);
    }

    /** 시크릿 키 뒤에 ':'를 붙여 Base64로 인코딩한 Basic 인증 (비밀번호 자리는 비움) */
    private void authorize(HttpHeaders headers) {
        headers.setBasicAuth(properties.secretKey(), "");
    }

    /**
     * 토스 에러 응답 {code, message}를 예외로 바꾼다. 5xx는 처리 여부를 알 수 없는 오류로 본다.
     * 본문이 JSON이 아니면 code는 HTTP_상태, 메시지는 정해진 문구를 쓴다.
     */
    private TossPaymentsException toException(HttpStatusCode status, byte[] body) {
        String code = "HTTP_" + status.value();
        String message = status.is5xxServerError() ? SERVER_ERROR_MESSAGE : CLIENT_ERROR_MESSAGE;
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
        log.warn("[토스 API] 에러 응답: HTTP {}, code={}", status.value(), code);
        return new TossPaymentsException(status.value(), code, message, status.is5xxServerError());
    }
}
