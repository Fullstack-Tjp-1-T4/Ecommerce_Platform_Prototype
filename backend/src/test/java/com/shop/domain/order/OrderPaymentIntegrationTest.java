package com.shop.domain.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willReturn;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.cart.entity.CartItem;
import com.shop.domain.cart.repository.CartItemRepository;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.service.MaxPerMemberBackfill;
import com.shop.domain.groupbuy.service.ShippingTierBackfill;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.order.service.GroupBuyStatusService;
import com.shop.domain.order.service.OrderService;
import com.shop.domain.payment.client.TossPaymentResponse;
import com.shop.domain.payment.client.TossPaymentsClient;
import com.shop.domain.payment.client.TossPaymentsException;
import com.shop.domain.payment.entity.PaymentEvent;
import com.shop.domain.payment.entity.PaymentLog;
import com.shop.domain.payment.entity.PaymentStatus;
import com.shop.domain.payment.exception.RefundFailedException;
import com.shop.domain.payment.repository.PaymentLogRepository;
import com.shop.domain.payment.repository.PaymentRepository;
import com.shop.domain.payment.service.PaymentCleanupService;
import com.shop.domain.payment.service.PaymentService;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 주문·결제·참여 취소·마감·자동 환불·배송·구매 확정 통합 테스트 (백엔드C).
 * H2 + 메모리 토큰 저장소. 토스 API는 Mockito로 대신한다. (실제 결제 요청은 나가지 않음)
 * 스케줄러는 test 프로필에서 꺼져 있으므로, 스케줄러가 부르는 서비스 메서드에 시각(now)을 넘겨 직접 부른다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderPaymentIntegrationTest {

    /** TossPaymentsClient가 통신 실패·5xx에 담는 사용자용 문구 (토스 URL·paymentKey 없음) */
    private static final String NETWORK_ERROR_MESSAGE = "결제 서비스와 통신하지 못했습니다. 잠시 후 다시 시도해 주세요.";
    private static final String SERVER_ERROR_MESSAGE = "결제 서비스에 일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.";
    private static final String NOT_CONFIGURED_MESSAGE = "결제 서비스 설정 오류로 결제를 진행할 수 없습니다. 관리자에게 문의해 주세요.";

    private static final String PASSWORD = "password123";
    private static final int ITEM_PRICE = 10_000;
    private static final int TOTAL_SHIPPING_FEE = 9_000;
    private static final String THUMBNAIL_URL = "https://example.com/airpods.png";

    @MockitoBean
    TossPaymentsClient tossPaymentsClient;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    GroupBuyRepository groupBuyRepository;

    @Autowired
    CartItemRepository cartItemRepository;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    OrderItemRepository orderItemRepository;

    @Autowired
    PaymentRepository paymentRepository;

    @Autowired
    PaymentLogRepository paymentLogRepository;

    @Autowired
    OrderService orderService;

    @Autowired
    PaymentService paymentService;

    @Autowired
    PaymentCleanupService paymentCleanupService;

    @Autowired
    GroupBuyStatusService groupBuyStatusService;

    @Autowired
    MaxPerMemberBackfill maxPerMemberBackfill;

    @Autowired
    ShippingTierBackfill shippingTierBackfill;

    @Autowired
    TransactionTemplate transactionTemplate;

    /** 서비스와 같은 공통 시계(ClockConfig). 테스트 데이터의 시각도 이 시계 기준으로 만든다. */
    @Autowired
    Clock clock;

    private Product product;

    @BeforeEach
    void setUp() {
        cleanUp();
        Category category = categoryRepository.save(Category.create("주문테스트"));
        product = productRepository.save(
                Product.create(category, "에어팟 맥스", "설명", THUMBNAIL_URL, ItemCondition.NEW));
        // 토스는 기본으로 승인·취소 성공을 돌려준다
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong(), anyString()))
                .willAnswer(invocation -> tossDone(invocation.getArgument(0), invocation.getArgument(1),
                        invocation.<Long>getArgument(2)));
        given(tossPaymentsClient.cancel(anyString(), anyString(), any(), anyString()))
                .willAnswer(invocation -> tossCanceled(invocation.getArgument(0)));
    }

    /** 다른 테스트 클래스와 같은 H2 DB를 쓰므로 끝나면 FK 순서대로 지운다 (회원 테스트의 deleteAllInBatch가 막히지 않게) */
    @AfterEach
    void tearDown() {
        cleanUp();
    }

    // ===== 주문·결제 승인 =====

    @Test
    @DisplayName("주문 생성(PENDING) → 결제 승인(PAID): 판매 수량·참여 인원 증가, 장바구니 비움, 결제·로그 저장")
    void orderAndConfirm() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10); // 1인당 배송비 3,000원
        cartItemRepository.save(CartItem.create(buyer.member(), groupBuy, 2));

        JsonNode order = data(createOrderRequest(buyer, List.of(item(groupBuy, 2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.totalPrice").value(23_000)) // 10,000 × 2 + 3,000
                .andExpect(jsonPath("$.data.orderName").value("에어팟 맥스"))
                .andReturn());
        assertThat(orderNumber(order)).matches("ORD\\d{14}-[A-Z2-9]{8}");
        assertThat(reload(groupBuy).getCurrentCount()).isZero(); // 주문할 때는 수량을 차감하지 않는다

        confirmRequest(buyer, "pk-1", order, 23_000)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("PAID"))
                .andExpect(jsonPath("$.data.paymentStatus").value("DONE"))
                .andExpect(jsonPath("$.data.amount").value(23_000))
                .andExpect(jsonPath("$.data.method").value("카드"));

        verify(tossPaymentsClient).confirm("pk-1", orderNumber(order), 23_000L, "confirm-" + orderNumber(order));
        GroupBuy paid = reload(groupBuy);
        assertThat(paid.getCurrentCount()).isEqualTo(2);
        assertThat(paid.getParticipantCount()).isEqualTo(1);
        assertThat(cartItemRepository.findByMemberIdAndGroupBuyId(buyer.id(), groupBuy.getId())).isEmpty();
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.DONE);
        assertThat(events(order)).containsExactly(PaymentEvent.REQUEST, PaymentEvent.APPROVE);

        mockMvc.perform(get("/api/orders/{orderId}", orderId(order)).header(HttpHeaders.AUTHORIZATION, buyer.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.cancelable").value(true))
                .andExpect(jsonPath("$.data.confirmable").value(false))
                .andExpect(jsonPath("$.data.receiverName").value("홍길동"))
                .andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].shippingFee").value(3_000))
                .andExpect(jsonPath("$.data.items[0].amount").value(23_000))
                .andExpect(jsonPath("$.data.payment.status").value("DONE"));
    }

    @Test
    @DisplayName("같은 paymentKey로 다시 승인 요청하면 처음 결과를 돌려주고 토스는 한 번만 부른다. 다른 키면 409 PAYMENT_002")
    void confirmTwice() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        int amount = order.get("totalPrice").asInt();

        confirmRequest(buyer, "pk-1", order, amount).andExpect(status().isOk());
        confirmRequest(buyer, "pk-1", order, amount)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("PAID"));
        confirmRequest(buyer, "pk-other", order, amount)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_002"));

        verify(tossPaymentsClient, times(1)).confirm(anyString(), anyString(), anyLong(), anyString());
        assertThat(reload(groupBuy).getCurrentCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("금액이 다르면 400 PAYMENT_001: 토스를 부르지 않고 주문은 FAILED, 수량 그대로, FAIL 로그")
    void amountMismatch() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));

        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt() - 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAYMENT_001"));

        verify(tossPaymentsClient, never()).confirm(anyString(), anyString(), anyLong(), anyString());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
        assertThat(reload(groupBuy).getCurrentCount()).isZero();
        assertThat(lastLog(order)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.FAIL, "PAYMENT_001");

        // 실패한 주문은 다시 결제할 수 없다 (주문을 새로 만든다)
        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_002"));
    }

    @Test
    @DisplayName("승인 요청 입력값 검증: paymentKey 빈 값·amount 0·orderId 65자 → 400 COMMON_001 (토스를 부르지 않고 주문은 PENDING 그대로)")
    void confirmRequestValidation() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        int amount = order.get("totalPrice").asInt();

        rawConfirm(buyer, Map.of("paymentKey", "", "orderId", orderNumber(order), "amount", amount))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value("paymentKey: paymentKey를 입력해 주세요."));
        rawConfirm(buyer, Map.of("paymentKey", "pk-1", "orderId", orderNumber(order), "amount", 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("amount: amount는 1 이상이어야 합니다."));
        rawConfirm(buyer, Map.of("paymentKey", "pk-1", "orderId", "O".repeat(65), "amount", amount))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("orderId: orderId(주문 번호)가 너무 깁니다."));

        verify(tossPaymentsClient, never()).confirm(anyString(), anyString(), anyLong(), anyString());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    @DisplayName("토스 시크릿 키 미설정: 502 PAYMENT_003, 메시지에 설정 이름 없음, 보상 취소 없음, 주문 FAILED")
    void secretKeyNotConfigured() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        willThrow(new TossPaymentsException(0, "SECRET_KEY_NOT_SET", NOT_CONFIGURED_MESSAGE, false))
                .given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());

        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_003"))
                .andExpect(jsonPath("$.message").value("결제 승인에 실패했습니다. (" + NOT_CONFIGURED_MESSAGE + ")"));

        verify(tossPaymentsClient, never()).getPayment(anyString());
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
        assertThat(lastLog(order)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.FAIL, "SECRET_KEY_NOT_SET");
    }

    @Test
    @DisplayName("토스가 승인을 거절하면 502 PAYMENT_003: 전체 롤백, 주문 FAILED, 보상 취소는 하지 않는다")
    void tossRejected() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        willThrow(new TossPaymentsException(400, "REJECT_CARD_PAYMENT", "한도초과 혹은 잔액부족으로 결제에 실패했습니다.", false))
                .given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());

        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_003"));

        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
        GroupBuy after = reload(groupBuy);
        assertThat(after.getCurrentCount()).isZero();
        assertThat(after.getParticipantCount()).isZero();
        assertThat(lastLog(order)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.FAIL, "REJECT_CARD_PAYMENT");
    }

    @Test
    @DisplayName("토스 응답을 못 받으면(승인됐을 수도 있음) 롤백 후 토스 취소로 보상하고 주문은 FAILED")
    void tossUnknownResultIsCompensated() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());
        given(tossPaymentsClient.getPayment("pk-1"))
                .willReturn(tossDone("pk-1", orderNumber(order), order.get("totalPrice").asLong()));

        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_003"))
                .andExpect(jsonPath("$.message").value("결제 승인에 실패했습니다. (" + NETWORK_ERROR_MESSAGE + ")"));

        verify(tossPaymentsClient).getPayment("pk-1");
        verify(tossPaymentsClient).cancel(eq("pk-1"), anyString(), isNull(), eq("compensate-" + orderNumber(order)));
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
        assertThat(events(order)).containsExactly(PaymentEvent.REQUEST, PaymentEvent.FAIL, PaymentEvent.CANCEL);
        GroupBuy after = reload(groupBuy);
        assertThat(after.getCurrentCount()).isZero();
        assertThat(after.getParticipantCount()).isZero();
    }

    @Test
    @DisplayName("토스 결제 상태가 DONE이 아니면(가상계좌 입금 대기 등) 실패로 보고 토스 취소로 정리한다")
    void tossNotDoneIsCompensated() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        TossPaymentResponse waiting = new TossPaymentResponse("pk-1", orderNumber(order), "에어팟 맥스",
                "WAITING_FOR_DEPOSIT", "가상계좌", 13_000L, 13_000L, OffsetDateTime.now(), null);
        willReturn(waiting).given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());
        given(tossPaymentsClient.getPayment("pk-1")).willReturn(waiting);

        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_003"));

        verify(tossPaymentsClient).cancel(eq("pk-1"), anyString(), isNull(), eq("compensate-" + orderNumber(order)));
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
        assertThat(paymentLogRepository.findByOrderIdOrderByIdAsc(orderId(order)))
                .extracting(PaymentLog::getResultCode).contains("NOT_DONE");
    }

    @Test
    @DisplayName("토스 승인 뒤 DB 저장이 실패하면(payment_key 중복으로 흉내) 롤백 후 토스 취소로 보상, 주문 FAILED")
    void dbErrorAfterApprovalIsCompensated() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode first = orderAndPay(buyer, List.of(item(groupBuy, 1)));
        JsonNode second = createOrder(buyer, List.of(item(groupBuy, 1)));
        // 저장 실패를 흉내 내려고 첫 주문의 키를 썼지만, 토스는 이 키를 두 번째 주문의 결제로 확인해 준 상황
        given(tossPaymentsClient.getPayment(paymentKey(first)))
                .willReturn(tossDone(paymentKey(first), orderNumber(second), second.get("totalPrice").asLong()));

        confirmRequest(buyer, paymentKey(first), second, second.get("totalPrice").asInt())
                .andExpect(status().isInternalServerError());

        verify(tossPaymentsClient).cancel(eq(paymentKey(first)), anyString(), isNull(),
                eq("compensate-" + orderNumber(second)));
        assertThat(orderStatus(second)).isEqualTo(OrderStatus.FAILED);
        assertThat(paymentLogRepository.findByOrderIdOrderByIdAsc(orderId(second)))
                .extracting(PaymentLog::getResultCode).contains("DB_ERROR_AFTER_APPROVAL");
        assertThat(reload(groupBuy).getCurrentCount()).isEqualTo(1); // 두 번째 주문의 수량 증가는 롤백
    }

    @Test
    @DisplayName("다른 주문의 결제 키로 승인 요청 + 토스 응답 없음: 토스 조회 결과 주문 번호가 달라 취소하지 않는다 (첫 주문 결제는 그대로)")
    void compensationSkippedForOtherOrdersKey() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode first = orderAndPay(buyer, List.of(item(groupBuy, 1)));
        JsonNode second = createOrder(buyer, List.of(item(groupBuy, 1)));
        willThrow(new TossPaymentsException(500, "HTTP_500", SERVER_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());
        given(tossPaymentsClient.getPayment(paymentKey(first)))
                .willReturn(tossDone(paymentKey(first), orderNumber(first), first.get("totalPrice").asLong()));

        confirmRequest(buyer, paymentKey(first), second, second.get("totalPrice").asInt())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_003"));

        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
        assertThat(orderStatus(first)).isEqualTo(OrderStatus.PAID);
        assertThat(paymentStatus(first)).isEqualTo(PaymentStatus.DONE);
        assertThat(orderStatus(second)).isEqualTo(OrderStatus.FAILED);
        assertThat(lastLog(second)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.FAIL, "COMPENSATION_SKIPPED");
        assertThat(reload(groupBuy).getCurrentCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("보상 취소 전 토스 조회가 실패하면 취소하지 않고 FAIL 로그(COMPENSATION_LOOKUP_FAILED)를 남긴다")
    void compensationNotCanceledWhenLookupFails() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).getPayment("pk-1");

        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_003"));

        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
        assertThat(lastLog(order)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.FAIL, "COMPENSATION_LOOKUP_FAILED");
    }

    @Test
    @DisplayName("보상 취소도 실패하면 502 PAYMENT_003, 주문 FAILED, 취소 실패 코드로 FAIL 로그. 메시지에 내부 정보 없음")
    void compensationCancelFails() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());
        given(tossPaymentsClient.getPayment("pk-1"))
                .willReturn(tossDone("pk-1", orderNumber(order), order.get("totalPrice").asLong()));
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).cancel(anyString(), anyString(), any(), anyString());

        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_003"));

        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
        assertThat(events(order)).containsExactly(PaymentEvent.REQUEST, PaymentEvent.FAIL, PaymentEvent.FAIL);
        assertThat(paymentLogRepository.findByOrderIdOrderByIdAsc(orderId(order)))
                .extracting(PaymentLog::getMessage)
                .allSatisfy(message -> assertThat(message).doesNotContain("pk-1", "tosspayments.com", "TOSS_SECRET_KEY"));
    }

    @Test
    @DisplayName("결제 승인 시점에 남은 수량이 부족하면 409 ORDER_002: 토스를 부르지 않고 한정 수량을 넘지 않는다")
    void soldOutAtConfirm() throws Exception {
        GroupBuy groupBuy = openGroupBuy(1, 5);
        Buyer first = buyer("buyer1");
        Buyer second = buyer("buyer2");
        JsonNode firstOrder = createOrder(first, List.of(item(groupBuy, 3)));
        JsonNode secondOrder = createOrder(second, List.of(item(groupBuy, 3))); // 주문 때는 남은 수량 5라 둘 다 만들어진다

        confirmRequest(first, paymentKey(firstOrder), firstOrder, firstOrder.get("totalPrice").asInt())
                .andExpect(status().isOk());
        confirmRequest(second, paymentKey(secondOrder), secondOrder, secondOrder.get("totalPrice").asInt())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_002"));

        verify(tossPaymentsClient, times(1)).confirm(anyString(), anyString(), anyLong(), anyString());
        assertThat(reload(groupBuy).getCurrentCount()).isEqualTo(3);
        assertThat(orderStatus(secondOrder)).isEqualTo(OrderStatus.FAILED);
        assertThat(lastLog(secondOrder).getResultCode()).isEqualTo("ORDER_002");
    }

    @Test
    @DisplayName("결제 전에 마감 시각이 지나면 400 GROUP_BUY_004, 토스를 부르지 않는다")
    void closedBeforeConfirm() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        moveEndAtToPast(groupBuy);

        confirmRequest(buyer, paymentKey(order), order, order.get("totalPrice").asInt())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_004"));

        verify(tossPaymentsClient, never()).confirm(anyString(), anyString(), anyLong(), anyString());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
    }

    @Test
    @DisplayName("참여 인원은 회원 1명당 1번: 같은 회원이 두 번 주문해도 1명, 둘 다 취소해야 0명")
    void participantCountedOncePerMember() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode first = orderAndPay(buyer, List.of(item(groupBuy, 1)));
        JsonNode second = orderAndPay(buyer, List.of(item(groupBuy, 2)));

        GroupBuy paid = reload(groupBuy);
        assertThat(paid.getCurrentCount()).isEqualTo(3);
        assertThat(paid.getParticipantCount()).isEqualTo(1);

        cancelRequest(buyer, first).andExpect(status().isOk());
        GroupBuy afterFirstCancel = reload(groupBuy);
        assertThat(afterFirstCancel.getCurrentCount()).isEqualTo(2);
        assertThat(afterFirstCancel.getParticipantCount()).isEqualTo(1); // 다른 주문으로 아직 참여 중

        cancelRequest(buyer, second).andExpect(status().isOk());
        GroupBuy afterSecondCancel = reload(groupBuy);
        assertThat(afterSecondCancel.getCurrentCount()).isZero();
        assertThat(afterSecondCancel.getParticipantCount()).isZero();
    }

    // ===== 한정 수량이 다 팔리면 바로 마감 (C29) =====

    @Test
    @DisplayName("C29-1. 마지막 수량을 결제하면 그 승인에서 바로 마감: 참여 인원 ≥ 목표면 SUCCESS, 자동 환불 대상 없음")
    void soldOutClosesImmediatelyWithSuccess() throws Exception {
        GroupBuy groupBuy = openGroupBuy(2, 4); // 1인 최대 2개
        orderAndPay(buyer("buyer1"), List.of(item(groupBuy, 2)));
        assertThat(reload(groupBuy).getStatus()).isEqualTo(GroupBuyStatus.OPEN);

        Buyer last = buyer("buyer2");
        JsonNode lastOrder = createOrder(last, List.of(item(groupBuy, 2)));
        confirmRequest(last, paymentKey(lastOrder), lastOrder, lastOrder.get("totalPrice").asInt())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("PAID"));

        GroupBuy closed = reload(groupBuy);
        assertThat(closed.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        assertThat(closed.getCurrentCount()).isEqualTo(4);
        assertThat(closed.getParticipantCount()).isEqualTo(2);
        assertThat(closed.getEndAt()).isAfter(LocalDateTime.now(clock)); // 예정 마감 시각은 그대로
        assertThat(paymentService.findRefundTargetIds()).isEmpty();
        assertThat(groupBuyStatusService.findClosableOpenIds(LocalDateTime.now(clock))).isEmpty();
    }

    @Test
    @DisplayName("C29-2. 다 팔렸지만 참여 인원이 목표 미달이면(한 회원이 여러 개) 바로 FAILED → 자동 환불 "
            + "(1인당 수량 제한 이전 데이터: 지금은 API로 만들 수 없는 상황)")
    void soldOutButShortOfTargetFails() throws Exception {
        GroupBuy groupBuy = openGroupBuy(3, 3);
        setMaxPerMember(groupBuy, 3); // 제한 규칙(최대 1개)보다 크게: 제한 이전에 등록된 공동구매를 흉내 낸다
        Buyer buyer = buyer("buyer1");
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 3)));

        GroupBuy closed = reload(groupBuy);
        assertThat(closed.getStatus()).isEqualTo(GroupBuyStatus.FAILED);
        assertThat(closed.getParticipantCount()).isEqualTo(1);

        List<Long> targets = paymentService.findRefundTargetIds();
        assertThat(targets).hasSize(1);
        assertThat(paymentService.refundFailedGroupBuyItem(targets.get(0), LocalDateTime.now(clock))).isTrue();
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.CANCELED);
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.CANCELED);
    }

    @Test
    @DisplayName("C29-3. 수량이 남아 있으면 OPEN 그대로, 스케줄러 마감 대상도 아니다")
    void remainingKeepsOpen() throws Exception {
        GroupBuy groupBuy = openGroupBuy(1, 3);
        orderAndPay(buyer("buyer1"), List.of(item(groupBuy, 2)));

        assertThat(reload(groupBuy).getStatus()).isEqualTo(GroupBuyStatus.OPEN);
        assertThat(groupBuyStatusService.findClosableOpenIds(LocalDateTime.now(clock))).isEmpty();
        assertThat(groupBuyStatusService.close(groupBuy.getId(), LocalDateTime.now(clock))).isEmpty();
    }

    @Test
    @DisplayName("C29-4. 마지막 수량 결제를 토스가 거절하면 마감도 롤백: OPEN, 판매 수량 0")
    void soldOutCloseRollsBackWhenTossRejects() throws Exception {
        GroupBuy groupBuy = openGroupBuy(1, 1);
        Buyer buyer = buyer("buyer1");
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        willThrow(new TossPaymentsException(400, "REJECT_CARD_PAYMENT", "한도초과 혹은 잔액부족으로 결제에 실패했습니다.", false))
                .given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());

        confirmRequest(buyer, paymentKey(order), order, order.get("totalPrice").asInt())
                .andExpect(status().isBadGateway());

        GroupBuy after = reload(groupBuy);
        assertThat(after.getStatus()).isEqualTo(GroupBuyStatus.OPEN);
        assertThat(after.getCurrentCount()).isZero();
        assertThat(after.getParticipantCount()).isZero();
    }

    @Test
    @DisplayName("C29-5. 다 팔려 마감된 뒤에는 결제 완료 주문을 참여 취소할 수 없다: 409 ORDER_005 (C32)")
    void cannotCancelAfterSoldOutClose() throws Exception {
        GroupBuy groupBuy = openGroupBuy(1, 2);
        Buyer buyer = buyer("buyer1");
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 2)));
        assertThat(reload(groupBuy).getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);

        cancelRequest(buyer, order)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_005"));

        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PAID);
        assertThat(reload(groupBuy).getCurrentCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("C29-6. 다 팔려 마감된 뒤 결제 대기 주문을 승인하면 400 GROUP_BUY_004, 토스를 부르지 않는다")
    void pendingConfirmAfterSoldOutClose() throws Exception {
        GroupBuy groupBuy = openGroupBuy(1, 2);
        Buyer late = buyer("buyer2");
        JsonNode lateOrder = createOrder(late, List.of(item(groupBuy, 1))); // 이때는 남은 수량 2
        orderAndPay(buyer("buyer1"), List.of(item(groupBuy, 2)));          // 다 팔려 바로 마감

        confirmRequest(late, paymentKey(lateOrder), lateOrder, lateOrder.get("totalPrice").asInt())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_004"));

        verify(tossPaymentsClient, times(1)).confirm(anyString(), anyString(), anyLong(), anyString());
        assertThat(orderStatus(lateOrder)).isEqualTo(OrderStatus.FAILED);
        assertThat(lastLog(lateOrder).getResultCode()).isEqualTo("GROUP_BUY_004");
        assertThat(reload(groupBuy).getCurrentCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("C29-7. 장바구니 주문(공동구매 2개)에서 다 팔린 공동구매만 마감한다")
    void cartOrderClosesOnlySoldOutGroupBuy() throws Exception {
        GroupBuy soldOut = openGroupBuy(1, 1);
        GroupBuy remaining = openGroupBuy(2, 5);

        orderAndPay(buyer("buyer1"), List.of(item(soldOut, 1), item(remaining, 1)));

        assertThat(reload(soldOut).getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        assertThat(reload(remaining).getStatus()).isEqualTo(GroupBuyStatus.OPEN);
        assertThat(reload(remaining).getCurrentCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("C29-8. 스케줄러 보조: 다 팔렸는데 아직 OPEN인 데이터(배포 전 매진 등)를 마감 시각 전이어도 마감한다")
    void schedulerClosesSoldOutOpenData() {
        GroupBuy soldOut = openGroupBuy(2, 3);
        GroupBuy soldOutShort = openGroupBuy(3, 3);
        GroupBuy normal = openGroupBuy(2, 3);
        jdbcTemplate.update("update group_buy set current_count = 3, participant_count = 2 where group_buy_id = ?",
                soldOut.getId());
        jdbcTemplate.update("update group_buy set current_count = 3, participant_count = 1 where group_buy_id = ?",
                soldOutShort.getId());
        jdbcTemplate.update("update group_buy set current_count = 2, participant_count = 2 where group_buy_id = ?",
                normal.getId());
        LocalDateTime now = LocalDateTime.now(clock);

        assertThat(groupBuyStatusService.findClosableOpenIds(now))
                .containsExactly(soldOut.getId(), soldOutShort.getId());
        assertThat(groupBuyStatusService.close(soldOut.getId(), now)).contains(GroupBuyStatus.SUCCESS);
        assertThat(groupBuyStatusService.close(soldOutShort.getId(), now)).contains(GroupBuyStatus.FAILED);
        assertThat(groupBuyStatusService.close(normal.getId(), now)).isEmpty();
        assertThat(groupBuyStatusService.close(soldOut.getId(), now)).isEmpty(); // 이미 마감
        assertThat(groupBuyStatusService.findClosableOpenIds(now)).isEmpty();
    }

    @Test
    @DisplayName("C29-11. 다 팔려 마감되면 장바구니 담기·주문 생성은 GROUP_BUY_004, 이미 담긴 항목은 purchasable=false")
    void cartAfterSoldOutClose() throws Exception {
        GroupBuy groupBuy = openGroupBuy(1, 2);
        Buyer waiting = buyer("buyer2");
        mockMvc.perform(post("/api/cart-items").header(HttpHeaders.AUTHORIZATION, waiting.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("groupBuyId", groupBuy.getId(), "quantity", 1))))
                .andExpect(status().isCreated());

        orderAndPay(buyer("buyer1"), List.of(item(groupBuy, 2))); // 다 팔려 바로 마감

        mockMvc.perform(get("/api/cart-items").header(HttpHeaders.AUTHORIZATION, waiting.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.items[0].remainingQuantity").value(0))
                .andExpect(jsonPath("$.data.items[0].purchasable").value(false));
        mockMvc.perform(post("/api/cart-items").header(HttpHeaders.AUTHORIZATION, waiting.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("groupBuyId", groupBuy.getId(), "quantity", 1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_004"));
        createOrderRequest(waiting, List.of(item(groupBuy, 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_004"));
    }

    // ===== 참여 취소 =====

    @Test
    @DisplayName("결제 대기 주문 취소: 본문 없이 호출, 토스 취소 없음, 이후 결제 불가")
    void cancelPending() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));

        cancelRequest(buyer, order)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"))
                .andExpect(jsonPath("$.data.payment").doesNotExist());

        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
        assertThat(events(order)).containsExactly(PaymentEvent.REQUEST, PaymentEvent.CANCEL);
        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_002"));
        verify(tossPaymentsClient, never()).confirm(anyString(), anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("결제 완료 주문 마감 전 취소: 수량·인원 되돌리고 토스로 전액 환불, 사유 전달")
    void cancelPaidBeforeDeadline() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 2))); // 23,000원

        mockMvc.perform(post("/api/orders/{orderId}/cancel", orderId(order))
                        .header(HttpHeaders.AUTHORIZATION, buyer.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "단순 변심"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"))
                .andExpect(jsonPath("$.data.refundedAmount").value(23_000))
                .andExpect(jsonPath("$.data.items[0].status").value("CANCELED"))
                .andExpect(jsonPath("$.data.payment.status").value("CANCELED"));

        verify(tossPaymentsClient).cancel(paymentKey(order), "단순 변심", 23_000L, "cancel-order-" + orderId(order));
        GroupBuy after = reload(groupBuy);
        assertThat(after.getCurrentCount()).isZero();
        assertThat(after.getParticipantCount()).isZero();
        assertThat(events(order)).containsExactly(PaymentEvent.REQUEST, PaymentEvent.APPROVE, PaymentEvent.CANCEL);
    }

    @Test
    @DisplayName("토스 환불이 실패하면 502 PAYMENT_004: 주문·수량·결제 모두 그대로(롤백), FAIL 로그는 남는다")
    void cancelRollsBackWhenTossCancelFails() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 2)));
        willThrow(new TossPaymentsException(400, "NOT_CANCELABLE_PAYMENT", "취소 할 수 없는 결제 입니다.", false))
                .given(tossPaymentsClient).cancel(anyString(), anyString(), any(), anyString());

        cancelRequest(buyer, order)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_004"));

        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PAID);
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.DONE);
        GroupBuy after = reload(groupBuy);
        assertThat(after.getCurrentCount()).isEqualTo(2);
        assertThat(after.getParticipantCount()).isEqualTo(1);
        assertThat(lastLog(order)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.FAIL, "NOT_CANCELABLE_PAYMENT");
    }

    @Test
    @DisplayName("마감 시각이 지나면(스케줄러 마감 처리 전이어도) 결제 완료 주문은 취소할 수 없다: 409 ORDER_005")
    void cannotCancelAfterDeadline() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(1, 10);
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 1)));

        moveEndAtToPast(groupBuy);
        cancelRequest(buyer, order)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_005"));

        assertThat(groupBuyStatusService.close(groupBuy.getId(), LocalDateTime.now(clock))).contains(GroupBuyStatus.SUCCESS);
        cancelRequest(buyer, order)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_005"));

        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PAID);
    }

    // ===== 마감·배송·구매 확정 =====

    @Test
    @DisplayName("목표 달성 마감 → 배송 단계(한 단계씩, 관리자만) → 구매 확정 → 리뷰 작성 자격")
    void shippingAndPurchaseConfirm() throws Exception {
        Buyer buyer = buyer("buyer1");
        Buyer other = buyer("buyer2");
        String admin = admin();
        GroupBuy groupBuy = openGroupBuy(1, 10);
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 1)));

        shippingRequest(admin, groupBuy, "READY") // 모집 중(OPEN)에는 바꿀 수 없다
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_007"));
        shippingRequest(buyer.token(), groupBuy, "READY") // 관리자만
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));

        assertThat(groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy))).contains(GroupBuyStatus.SUCCESS);
        assertThat(groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy))).isEmpty(); // 이미 마감됨

        shippingRequest(admin, groupBuy, "SHIPPING") // 단계 건너뛰기 불가
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_007"));
        shippingRequest(admin, groupBuy, "UNKNOWN") // 없는 값
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        purchaseConfirmRequest(buyer, order) // 배송 완료 전에는 구매 확정 불가
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_006"));

        shippingRequest(admin, groupBuy, "READY")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shippingStatus").value("READY"));
        shippingRequest(admin, groupBuy, "SHIPPING").andExpect(status().isOk());
        shippingRequest(admin, groupBuy, "DELIVERED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.shippingStatus").value("DELIVERED"))
                .andExpect(jsonPath("$.data.deliveredAt").isNotEmpty());
        shippingRequest(admin, groupBuy, "SHIPPING") // 되돌리기 불가
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_007"));

        Long orderItemId = orderItemRepository.findAll().get(0).getId();
        assertThat(orderService.isPurchaseConfirmed(buyer.id(), product.getId(), orderItemId)).isFalse(); // 확정 전

        mockMvc.perform(get("/api/orders/{orderId}", orderId(order)).header(HttpHeaders.AUTHORIZATION, buyer.token()))
                .andExpect(jsonPath("$.data.cancelable").value(false))
                .andExpect(jsonPath("$.data.confirmable").value(true))
                .andExpect(jsonPath("$.data.items[0].shippingStatus").value("DELIVERED"));
        purchaseConfirmRequest(buyer, order)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.confirmedAt").isNotEmpty());
        purchaseConfirmRequest(buyer, order) // 이미 확정
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_006"));

        // 리뷰 작성 자격 (백엔드B ReviewService.validatePurchaseConfirmed에서 쓸 메서드)
        assertThat(orderService.isPurchaseConfirmed(buyer.id(), product.getId(), orderItemId)).isTrue();
        assertThat(orderService.isPurchaseConfirmed(other.id(), product.getId(), orderItemId)).isFalse();
        assertThat(orderService.isPurchaseConfirmed(buyer.id(), product.getId() + 1, orderItemId)).isFalse();
        assertThat(orderService.isPurchaseConfirmed(buyer.id(), product.getId(), orderItemId + 1)).isFalse();
    }

    @Test
    @DisplayName("목표 미달 마감(FAILED) → 자동 환불: 토스 취소(멱등키 refund-item-{id}), 주문 CANCELED, 두 번 환불하지 않음")
    void failedGroupBuyIsRefunded() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 2))); // 23,000원
        LocalDateTime afterEnd = afterEnd(groupBuy);

        assertThat(groupBuyStatusService.findClosableOpenIds(groupBuy.getEndAt().minusMinutes(1))).isEmpty();
        assertThat(groupBuyStatusService.findClosableOpenIds(afterEnd)).containsExactly(groupBuy.getId());
        assertThat(groupBuyStatusService.close(groupBuy.getId(), afterEnd)).contains(GroupBuyStatus.FAILED);

        List<Long> targets = paymentService.findRefundTargetIds();
        assertThat(targets).hasSize(1);
        assertThat(paymentService.refundFailedGroupBuyItem(targets.get(0), afterEnd)).isTrue();
        assertThat(paymentService.refundFailedGroupBuyItem(targets.get(0), afterEnd)).isFalse();

        verify(tossPaymentsClient).cancel(eq(paymentKey(order)), anyString(), eq(23_000L),
                eq("refund-item-" + targets.get(0)));
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.CANCELED);
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.CANCELED);
        assertThat(paymentService.findRefundTargetIds()).isEmpty();
        GroupBuy closed = reload(groupBuy); // 판매 수량·참여 인원은 마감 당시 기록으로 남긴다
        assertThat(closed.getCurrentCount()).isEqualTo(2);
        assertThat(closed.getParticipantCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("자동 환불이 실패하면 롤백·FAIL 로그, 10분 안에는 다시 시도하지 않고 10분 뒤에 다시 시도한다")
    void refundRetryAfterTenMinutes() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 1)));
        groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy));
        Long orderItemId = paymentService.findRefundTargetIds().get(0);
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", "Read timed out", true))
                .given(tossPaymentsClient).cancel(anyString(), anyString(), any(), anyString());

        LocalDateTime now = LocalDateTime.now(clock);
        assertThatThrownBy(() -> paymentService.refundFailedGroupBuyItem(orderItemId, now))
                .isInstanceOf(RefundFailedException.class);
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PAID);
        assertThat(lastLog(order)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.FAIL, "NETWORK_ERROR");

        willAnswer(invocation -> tossCanceled(invocation.getArgument(0)))
                .given(tossPaymentsClient).cancel(anyString(), anyString(), any(), anyString());
        assertThat(paymentService.refundFailedGroupBuyItem(orderItemId, now.plusMinutes(5))).isFalse();
        assertThat(paymentService.refundFailedGroupBuyItem(orderItemId, now.plusMinutes(11))).isTrue();
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.CANCELED);
    }

    @Test
    @DisplayName("자동 환불 재시도 대기는 주문 상품 단위: 장바구니 주문에서 한 상품 환불이 실패해도 다른 실패 공동구매 상품은 바로 환불한다")
    void refundRetryWaitIsPerOrderItem() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy failedA = openGroupBuy(3, 10);
        GroupBuy failedB = openGroupBuy(3, 10);
        JsonNode order = orderAndPay(buyer, List.of(item(failedA, 1), item(failedB, 1)));
        groupBuyStatusService.close(failedA.getId(), afterEnd(failedA));
        groupBuyStatusService.close(failedB.getId(), afterEnd(failedB));
        List<Long> targets = paymentService.findRefundTargetIds();
        assertThat(targets).hasSize(2);
        Long itemA = targets.get(0);
        Long itemB = targets.get(1);
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).cancel(anyString(), anyString(), any(), eq("refund-item-" + itemA));

        LocalDateTime now = LocalDateTime.now(clock);
        assertThatThrownBy(() -> paymentService.refundFailedGroupBuyItem(itemA, now))
                .isInstanceOf(RefundFailedException.class);
        assertThat(paymentService.refundFailedGroupBuyItem(itemB, now)).isTrue(); // A의 실패와 상관없이 바로

        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PAID);
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.PARTIAL_CANCELED);
        PaymentLog failLog = paymentLogRepository.findByOrderIdOrderByIdAsc(orderId(order)).stream()
                .filter(log -> log.getEvent() == PaymentEvent.FAIL).findFirst().orElseThrow();
        assertThat(failLog.getOrderItemId()).isEqualTo(itemA);
        assertThat(failLog.getResultCode()).isEqualTo("NETWORK_ERROR");
    }

    @Test
    @DisplayName("토스가 아닌 오류로 자동 환불이 실패해도 FAIL 로그(UNEXPECTED_ERROR, 주문 상품 ID)를 남기고 재시도 간격을 지킨다")
    void unexpectedRefundErrorIsRecorded() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 1)));
        groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy));
        Long orderItemId = paymentService.findRefundTargetIds().get(0);
        // 결제 정보가 사라진 상황 → refund()에서 IllegalStateException (토스 오류가 아님)
        jdbcTemplate.update("delete from payment where order_id = ?", orderId(order));

        LocalDateTime now = LocalDateTime.now(clock);
        assertThatThrownBy(() -> paymentService.refundFailedGroupBuyItem(orderItemId, now))
                .isInstanceOf(IllegalStateException.class);

        assertThat(lastLog(order)).satisfies(log -> {
            assertThat(log.getEvent()).isEqualTo(PaymentEvent.FAIL);
            assertThat(log.getResultCode()).isEqualTo("UNEXPECTED_ERROR");
            assertThat(log.getOrderItemId()).isEqualTo(orderItemId);
            assertThat(log.getMessage()).isEqualTo("자동 환불 중 예상하지 못한 오류 (IllegalStateException)");
        });
        assertThat(paymentService.refundFailedGroupBuyItem(orderItemId, now.plusMinutes(5))).isFalse(); // 매분 재시도 안 함
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("자동 환불이 5번 실패하면 ERROR 로그를 남기고 자동 환불 대상에서 뺀다 (더는 토스를 부르지 않음)")
    void refundGivesUpAfterMaxAttempts(CapturedOutput output) throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 1)));
        groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy));
        Long orderItemId = paymentService.findRefundTargetIds().get(0);
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).cancel(anyString(), anyString(), any(), anyString());

        LocalDateTime now = LocalDateTime.now(clock);
        for (int attempt = 0; attempt < 5; attempt++) {
            LocalDateTime at = now.plusMinutes(11L * attempt);
            assertThat(paymentService.findRefundTargetIds()).containsExactly(orderItemId);
            assertThatThrownBy(() -> paymentService.refundFailedGroupBuyItem(orderItemId, at))
                    .isInstanceOf(RefundFailedException.class);
        }

        assertThat(output).contains("[자동 환불 중단] 5번 실패해", "orderItemId=" + orderItemId);
        assertThat(paymentService.findRefundTargetIds()).isEmpty();
        assertThat(paymentService.refundFailedGroupBuyItem(orderItemId, now.plusMinutes(60))).isFalse();
        verify(tossPaymentsClient, times(5)).cancel(anyString(), anyString(), any(), anyString());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PAID); // 사람이 처리할 때까지 그대로
    }

    @Test
    @DisplayName("장바구니 주문 중 실패한 공동구매만 부분 환불: 주문은 PAID 유지, 남은 상품은 배송 완료 후 구매 확정")
    void partialRefundForCartOrder() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy success = openGroupBuy(1, 10); // 1인당 배송비 9,000원
        GroupBuy failed = openGroupBuy(3, 10);  // 1인당 배송비 3,000원
        JsonNode order = orderAndPay(buyer, List.of(item(success, 1), item(failed, 1)));
        assertThat(order.get("totalPrice").asInt()).isEqualTo(32_000); // 19,000 + 13,000
        assertThat(order.get("orderName").asText()).isEqualTo("에어팟 맥스 외 1건");

        assertThat(groupBuyStatusService.close(success.getId(), afterEnd(success))).contains(GroupBuyStatus.SUCCESS);
        assertThat(groupBuyStatusService.close(failed.getId(), afterEnd(failed))).contains(GroupBuyStatus.FAILED);
        List<Long> targets = paymentService.findRefundTargetIds();
        assertThat(targets).hasSize(1);
        assertThat(paymentService.refundFailedGroupBuyItem(targets.get(0), afterEnd(failed))).isTrue();

        verify(tossPaymentsClient).cancel(eq(paymentKey(order)), anyString(), eq(13_000L),
                eq("refund-item-" + targets.get(0)));
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PAID);
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.PARTIAL_CANCELED);
        mockMvc.perform(get("/api/orders/{orderId}", orderId(order)).header(HttpHeaders.AUTHORIZATION, buyer.token()))
                .andExpect(jsonPath("$.data.refundedAmount").value(13_000))
                .andExpect(jsonPath("$.data.items", hasSize(2)));

        deliver(success);
        purchaseConfirmRequest(buyer, order)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"));
    }

    @Test
    @DisplayName("배송 완료 후 7일이 지나면 자동 구매 확정 (7일 전에는 대상 아님)")
    void autoConfirmAfterSevenDays() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(1, 10);
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 1)));
        assertThat(groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy))).contains(GroupBuyStatus.SUCCESS);
        deliver(groupBuy);
        LocalDateTime now = LocalDateTime.now(clock);

        assertThat(orderService.findAutoConfirmTargetIds(now.plusDays(6))).isEmpty();
        assertThat(orderService.findAutoConfirmTargetIds(now.plusDays(8))).containsExactly(orderId(order));
        assertThat(orderService.autoConfirm(orderId(order), now.plusDays(8))).isTrue();
        assertThat(orderService.autoConfirm(orderId(order), now.plusDays(8))).isFalse(); // 이미 확정
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.CONFIRMED);
    }

    // ===== 회원 탈퇴·권한·입력 검증·목록 =====

    @Test
    @DisplayName("결제 완료 주문이 있으면 탈퇴 불가 409 ORDER_008, 결제 대기 주문만 있으면 탈퇴 가능")
    void withdrawalBlockedWhilePaid() throws Exception {
        Buyer paid = buyer("buyer1");
        Buyer pending = buyer("buyer2");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        orderAndPay(paid, List.of(item(groupBuy, 1)));
        createOrder(pending, List.of(item(groupBuy, 1)));

        withdrawRequest(paid)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_008"));
        assertThat(memberRepository.findById(paid.id()).orElseThrow().isDeleted()).isFalse();

        withdrawRequest(pending).andExpect(status().isOk());
    }

    // ===== 1인당 구매 수량 제한 (max_per_member) =====

    @Test
    @DisplayName("L1. 공동구매 등록: 1인당 최대 구매 수량이 없거나 0이면 400 COMMON_001")
    void registerWithoutMaxPerMember() throws Exception {
        String admin = admin();
        createGroupBuyRequest(admin, 3, 10, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        createGroupBuyRequest(admin, 3, 10, 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        assertThat(groupBuyRepository.count()).isZero();
    }

    @Test
    @DisplayName("L2. 공동구매 등록: 1인당 최대 구매 수량이 floor(한정 수량 / 목표 인원)을 넘으면 400 GROUP_BUY_006")
    void registerOverMaxPerMember() throws Exception {
        createGroupBuyRequest(admin(), 3, 10, 4) // 상한 floor(10 / 3) = 3
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_006"))
                .andExpect(jsonPath("$.message").value(containsString("최대 3개")));
        assertThat(groupBuyRepository.count()).isZero();
    }

    @Test
    @DisplayName("L3. 상한과 같으면 201, 공동구매 상세·목록·상품 카드·상품 상세에 maxPerMember가 나온다")
    void registerAtLimitShowsMaxPerMember() throws Exception {
        long groupBuyId = data(createGroupBuyRequest(admin(), 3, 10, 3)
                .andExpect(status().isCreated()).andReturn()).asLong();

        mockMvc.perform(get("/api/group-buys/{id}", groupBuyId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maxPerMember").value(3));
        mockMvc.perform(get("/api/group-buys"))
                .andExpect(jsonPath("$.data.content[0].groupBuyId").value(groupBuyId))
                .andExpect(jsonPath("$.data.content[0].maxPerMember").value(3));
        mockMvc.perform(get("/api/products"))
                .andExpect(jsonPath("$.data.content[0].groupBuy.groupBuyId").value(groupBuyId))
                .andExpect(jsonPath("$.data.content[0].groupBuy.maxPerMember").value(3));
        mockMvc.perform(get("/api/products/{id}", product.getId()))
                .andExpect(jsonPath("$.data.groupBuy.maxPerMember").value(3));
    }

    @Test
    @DisplayName("L4. 장바구니 담기: 1인 최대 수량을 넘으면 409 GROUP_BUY_007")
    void cartAddOverLimit() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10); // 1인 최대 3개

        addCartRequest(buyer, groupBuy, 4)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_007"));
        assertThat(cartItemRepository.count()).isZero();
    }

    @Test
    @DisplayName("L5. 장바구니 담기: 이미 담긴 수량까지 합쳐서 세고, 장바구니 응답에 maxPerMember가 나온다")
    void cartAddCountsExistingQuantity() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);

        addCartRequest(buyer, groupBuy, 2).andExpect(status().is2xxSuccessful());
        addCartRequest(buyer, groupBuy, 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_007"));
        addCartRequest(buyer, groupBuy, 1).andExpect(status().is2xxSuccessful());

        mockMvc.perform(get("/api/cart-items").header(HttpHeaders.AUTHORIZATION, buyer.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].quantity").value(3))
                .andExpect(jsonPath("$.data.items[0].maxPerMember").value(3));
    }

    @Test
    @DisplayName("L6. 장바구니 수량 변경: 1인 최대 수량을 넘으면 409 GROUP_BUY_007, 수량은 그대로")
    void cartUpdateOverLimit() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        addCartRequest(buyer, groupBuy, 1).andExpect(status().is2xxSuccessful());
        Long cartItemId = cartItemRepository.findAll().get(0).getId();

        mockMvc.perform(patch("/api/cart-items/{id}", cartItemId).header(HttpHeaders.AUTHORIZATION, buyer.token())
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("quantity", 4))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_007"));
        assertThat(cartItemRepository.findById(cartItemId).orElseThrow().getQuantity()).isEqualTo(1);
    }

    @Test
    @DisplayName("L7. 장바구니: 이미 결제한 수량을 센다 (1인 최대 3개에 2개 결제했으면 2개 담기는 실패, 1개는 성공)")
    void cartCountsPaidQuantity() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        orderAndPay(buyer, List.of(item(groupBuy, 2)));

        addCartRequest(buyer, groupBuy, 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_007"))
                .andExpect(jsonPath("$.message").value(containsString("이미 결제한 수량 2개")));
        addCartRequest(buyer, groupBuy, 1).andExpect(status().is2xxSuccessful());
    }

    @Test
    @DisplayName("L8. 주문 생성: 수량이 1인 최대 수량보다 크면 409 GROUP_BUY_007, 주문은 만들지 않는다")
    void orderOverLimit() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);

        createOrderRequest(buyer, List.of(item(groupBuy, 4)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_007"));
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    @DisplayName("L9. 주문 생성: 이미 결제한 수량 + 주문 수량이 1인 최대 수량보다 크면 GROUP_BUY_007, 남은 만큼은 주문된다")
    void orderCountsPaidQuantity() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        orderAndPay(buyer, List.of(item(groupBuy, 2)));

        createOrderRequest(buyer, List.of(item(groupBuy, 2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_007"));
        createOrderRequest(buyer, List.of(item(groupBuy, 1))).andExpect(status().isCreated());
        // 다른 회원은 따로 센다
        createOrderRequest(buyer("buyer2"), List.of(item(groupBuy, 3))).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("L10. 주문 생성: 결제 대기 주문의 수량은 세지 않는다 (1인 최대 3개짜리 주문 2개 모두 생성)")
    void pendingOrdersAreNotCounted() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);

        createOrder(buyer, List.of(item(groupBuy, 3)));
        createOrder(buyer, List.of(item(groupBuy, 3)));

        assertThat(orderRepository.findAll()).hasSize(2)
                .allSatisfy(order -> assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING));
    }

    @Test
    @DisplayName("L11. 결제 승인: 대기 주문 2개 중 두 번째 승인이 제한을 넘으면 409 GROUP_BUY_007, 토스 미호출, 주문 FAILED")
    void secondConfirmOverLimitFails() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode first = createOrder(buyer, List.of(item(groupBuy, 2)));
        JsonNode second = createOrder(buyer, List.of(item(groupBuy, 2)));

        confirmRequest(buyer, paymentKey(first), first, first.get("totalPrice").asInt()).andExpect(status().isOk());
        confirmRequest(buyer, paymentKey(second), second, second.get("totalPrice").asInt())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_007"));

        assertThat(orderStatus(first)).isEqualTo(OrderStatus.PAID);
        assertThat(orderStatus(second)).isEqualTo(OrderStatus.FAILED);
        assertThat(lastLog(second).getResultCode()).isEqualTo("GROUP_BUY_007");
        GroupBuy after = reload(groupBuy);
        assertThat(after.getCurrentCount()).isEqualTo(2); // 두 번째 주문의 판매 수량 증가는 롤백
        assertThat(after.getParticipantCount()).isEqualTo(1);
        verify(tossPaymentsClient, times(1)).confirm(anyString(), anyString(), anyLong(), anyString());
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("L12. 취소·환불한 수량은 세지 않는다 (1인 최대까지 산 뒤 참여 취소하면 다시 살 수 있다)")
    void canceledQuantityIsNotCounted() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode first = orderAndPay(buyer, List.of(item(groupBuy, 3)));
        createOrderRequest(buyer, List.of(item(groupBuy, 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_007"));

        cancelRequest(buyer, first).andExpect(status().isOk());
        assertThat(orderStatus(first)).isEqualTo(OrderStatus.CANCELED);

        orderAndPay(buyer, List.of(item(groupBuy, 3)));
        assertThat(reload(groupBuy).getCurrentCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("L14. 1인 최대 수량을 지키며 다 팔면 항상 SUCCESS (회원마다 최대로 사서 참여 인원이 가장 적은 경우, 여러 조합)")
    void soldOutUnderLimitAlwaysSucceeds() throws Exception {
        // 규칙 자체: 1 ≤ T ≤ M ≤ 60 모든 조합에서 L = floor(M / T)이면 매진 시 최소 참여 인원 ceil(M / L) ≥ T
        for (int target = 1; target <= 60; target++) {
            for (int max = target; max <= 60; max++) {
                int perMember = GroupBuy.maxAllowedPerMember(max, target);
                assertThat(perMember).isGreaterThanOrEqualTo(1);
                assertThat((max + perMember - 1) / perMember).as("T=%d, M=%d", target, max)
                        .isGreaterThanOrEqualTo(target);
            }
        }

        // 실제 결제: 회원마다 1인 최대 수량(남은 수량이 적으면 남은 만큼)으로 사서 다 팔리면 그 승인에서 SUCCESS
        int[][] cases = {{3, 10}, {2, 5}, {4, 9}, {3, 3}};
        int buyerNo = 0;
        for (int[] c : cases) {
            GroupBuy groupBuy = openGroupBuy(c[0], c[1]);
            int perMember = groupBuy.getMaxPerMember();
            int remaining = c[1];
            while (remaining > 0) {
                int quantity = Math.min(perMember, remaining);
                orderAndPay(buyer("limit" + buyerNo++), List.of(item(groupBuy, quantity)));
                remaining -= quantity;
            }
            GroupBuy closed = reload(groupBuy);
            assertThat(closed.getStatus()).as("T=%d, M=%d", c[0], c[1]).isEqualTo(GroupBuyStatus.SUCCESS);
            assertThat(closed.getCurrentCount()).isEqualTo(c[1]);
            assertThat(closed.getParticipantCount()).isGreaterThanOrEqualTo(c[0]);
        }
        assertThat(paymentService.findRefundTargetIds()).isEmpty();
    }

    @Test
    @DisplayName("L15. 기존 행 보정: max_per_member가 0인 공동구매만 floor(한정 수량 / 목표 인원)으로 채우고, 두 번 돌려도 같다")
    void backfillMaxPerMember() {
        GroupBuy old = openGroupBuy(3, 10);
        GroupBuy tiny = openGroupBuy(2, 2);
        GroupBuy kept = openGroupBuy(2, 10);
        jdbcTemplate.update("update group_buy set max_per_member = 0 where group_buy_id in (?, ?)",
                old.getId(), tiny.getId());
        setMaxPerMember(kept, 2); // 관리자가 상한(5)보다 작게 정한 값은 그대로

        assertThat(maxPerMemberBackfill.backfill()).isEqualTo(2);
        assertThat(reload(old).getMaxPerMember()).isEqualTo(3);
        assertThat(reload(tiny).getMaxPerMember()).isEqualTo(1);
        assertThat(reload(kept).getMaxPerMember()).isEqualTo(2);

        assertThat(maxPerMemberBackfill.backfill()).isZero();
        assertThat(reload(old).getMaxPerMember()).isEqualTo(3);
    }

    // ===== 인원 구간별 배송비 (10명 미만 / 10~19명 / 20명 이상) =====

    @Test
    @DisplayName("S1. 등록: 구간 배송비가 없으면 COMMON_001, 인원이 많은 구간이 더 비싸면 GROUP_BUY_008, 같은 값은 허용")
    void registerShippingFeeTiers() throws Exception {
        String admin = admin();
        createTierGroupBuyRequest(admin, null, 9_000, 6_000)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        createTierGroupBuyRequest(admin, 9_000, 10_000, 6_000)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_008"));
        createTierGroupBuyRequest(admin, 12_000, 9_000, 9_500)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_008"));
        assertThat(groupBuyRepository.count()).isZero();

        long groupBuyId = data(createTierGroupBuyRequest(admin, 12_000, 12_000, 6_000)
                .andExpect(status().isCreated()).andReturn()).asLong();
        mockMvc.perform(get("/api/group-buys/{id}", groupBuyId))
                .andExpect(jsonPath("$.data.shippingFeeTiers[0].minParticipants").value(1))
                .andExpect(jsonPath("$.data.shippingFeeTiers[0].maxParticipants").value(9))
                .andExpect(jsonPath("$.data.shippingFeeTiers[0].shippingFee").value(12_000))
                .andExpect(jsonPath("$.data.shippingFeeTiers[1].minParticipants").value(10))
                .andExpect(jsonPath("$.data.shippingFeeTiers[2].minParticipants").value(20))
                .andExpect(jsonPath("$.data.shippingFeeTiers[2].maxParticipants").doesNotExist())
                .andExpect(jsonPath("$.data.shippingFeeTiers[2].shippingFee").value(6_000))
                .andExpect(jsonPath("$.data.perPersonShippingFee").value(12_000))
                // 10명 구간은 12,000원 그대로라 건너뛰고, 배송비가 내려가는 20명 구간을 안내
                .andExpect(jsonPath("$.data.nextTierParticipantsNeeded").value(20))
                .andExpect(jsonPath("$.data.nextTierShippingFee").value(6_000))
                .andExpect(jsonPath("$.data.finalShippingFee").doesNotExist());
    }

    @Test
    @DisplayName("S2. 응답: 9명이면 다음 참여자는 10~19명 구간 배송비, 다음 구간까지 1명 (공동구매 상세·목록·상품 카드·장바구니)")
    void tierShownInResponses() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000);
        setParticipantCount(groupBuy, 9);
        addCartRequest(buyer, groupBuy, 1).andExpect(status().is2xxSuccessful());

        mockMvc.perform(get("/api/group-buys/{id}", groupBuy.getId()))
                .andExpect(jsonPath("$.data.perPersonShippingFee").value(9_000))
                .andExpect(jsonPath("$.data.savedShippingFee").value(3_000)) // 개별 12,000원
                .andExpect(jsonPath("$.data.nextTierParticipantsNeeded").value(1))
                .andExpect(jsonPath("$.data.nextTierShippingFee").value(9_000));
        mockMvc.perform(get("/api/group-buys"))
                .andExpect(jsonPath("$.data.content[0].shippingFeeTiers[1].shippingFee").value(9_000));
        mockMvc.perform(get("/api/products"))
                .andExpect(jsonPath("$.data.content[0].groupBuy.perPersonShippingFee").value(9_000));
        mockMvc.perform(get("/api/cart-items").header(HttpHeaders.AUTHORIZATION, buyer.token()))
                .andExpect(jsonPath("$.data.items[0].perPersonShippingFee").value(9_000))
                .andExpect(jsonPath("$.data.items[0].totalPrice").value(19_000));

        setParticipantCount(groupBuy, 25);
        mockMvc.perform(get("/api/group-buys/{id}", groupBuy.getId()))
                .andExpect(jsonPath("$.data.perPersonShippingFee").value(6_000))
                .andExpect(jsonPath("$.data.nextTierParticipantsNeeded").doesNotExist())
                .andExpect(jsonPath("$.data.nextTierShippingFee").doesNotExist());
    }

    @Test
    @DisplayName("S3. 주문 생성: 본인 포함 인원의 구간 배송비 (9명에서 10번째는 10~19명 구간), 이미 참여한 회원은 +1 하지 않는다")
    void orderUsesJoinTier() throws Exception {
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000);
        setParticipantCount(groupBuy, 8);
        Buyer early = buyer("early");
        JsonNode earlyOrder = orderAndPay(early, List.of(item(groupBuy, 1))); // 9번째: 12,000원
        assertThat(earlyOrder.get("totalPrice").asInt()).isEqualTo(22_000);
        assertThat(reload(groupBuy).getParticipantCount()).isEqualTo(9);

        JsonNode newcomer = createOrder(buyer("newcomer"), List.of(item(groupBuy, 1))); // 10번째: 9,000원
        assertThat(newcomer.get("totalPrice").asInt()).isEqualTo(19_000);
        JsonNode again = createOrder(early, List.of(item(groupBuy, 1))); // 이미 참여 중: 9명 구간 12,000원
        assertThat(again.get("totalPrice").asInt()).isEqualTo(22_000);
    }

    @Test
    @DisplayName("S4. 결제 승인 때 구간이 내려갔으면(주문 뒤 인원 증가) 그대로 승인하고 낸 배송비는 유지한다")
    void confirmWhenTierLowered() throws Exception {
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000);
        setParticipantCount(groupBuy, 8);
        Buyer buyer = buyer("buyer1");
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1))); // 12,000원
        setParticipantCount(groupBuy, 12);

        confirmRequest(buyer, paymentKey(order), order, 22_000).andExpect(status().isOk());

        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PAID);
        assertThat(orderItemRepository.findAll().get(0).getShippingFee()).isEqualTo(12_000);
        assertThat(reload(groupBuy).getParticipantCount()).isEqualTo(13);
    }

    @Test
    @DisplayName("S5. 결제 승인 때 구간이 올라갔으면(참여 취소로 경계 아래) 409 ORDER_009, 토스 미호출, 주문 FAILED, 수량·인원 롤백")
    void confirmWhenTierRaisedFails() throws Exception {
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000);
        setParticipantCount(groupBuy, 9);
        Buyer buyer = buyer("buyer1");
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1))); // 10번째: 9,000원
        setParticipantCount(groupBuy, 5);

        confirmRequest(buyer, paymentKey(order), order, 19_000)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_009"));

        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
        assertThat(lastLog(order).getResultCode()).isEqualTo("ORDER_009");
        GroupBuy after = reload(groupBuy);
        assertThat(after.getCurrentCount()).isZero();
        assertThat(after.getParticipantCount()).isEqualTo(5);
        verify(tossPaymentsClient, never()).confirm(anyString(), anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("S6. 목표 달성 마감 때 최종 인원 구간으로 확정 배송비 저장: 스케줄러 마감·매진 즉시 마감(C29) 모두")
    void finalShippingFeeOnSuccess() throws Exception {
        GroupBuy byTime = tierGroupBuy(12_000, 9_000, 6_000);
        orderAndPay(buyer("buyer1"), List.of(item(byTime, 1)));
        setParticipantCount(byTime, 21);
        moveEndAtToPast(byTime);
        assertThat(groupBuyStatusService.close(byTime.getId(), afterEnd(byTime))).contains(GroupBuyStatus.SUCCESS);
        assertThat(reload(byTime).getFinalShippingFee()).isEqualTo(6_000);

        // 한정 2개, 1인 최대 1개: 9명에서 2명이 결제해 11명이 되는 순간 매진 마감 → 10~19명 구간
        LocalDateTime now = LocalDateTime.now(clock);
        GroupBuy soldOut = groupBuyRepository.save(GroupBuy.create(product, "미국", ITEM_PRICE, TOTAL_SHIPPING_FEE,
                12_000, new ShippingFeeTiers(12_000, 9_000, 6_000), 2, 2, 1, now.minusDays(1), now.plusDays(1)));
        setParticipantCount(soldOut, 9);
        orderAndPay(buyer("buyer2"), List.of(item(soldOut, 1)));
        assertThat(reload(soldOut).getFinalShippingFee()).isNull();
        orderAndPay(buyer("buyer3"), List.of(item(soldOut, 1)));
        GroupBuy closed = reload(soldOut);
        assertThat(closed.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        assertThat(closed.getFinalShippingFee()).isEqualTo(9_000);
        mockMvc.perform(get("/api/group-buys/{id}", soldOut.getId()))
                .andExpect(jsonPath("$.data.finalShippingFee").value(9_000))
                .andExpect(jsonPath("$.data.perPersonShippingFee").value(9_000))
                .andExpect(jsonPath("$.data.nextTierParticipantsNeeded").doesNotExist());
    }

    @Test
    @DisplayName("S7. 목표 미달(FAILED) 마감은 확정 배송비 없음, 기존 전액 자동 환불 그대로이고 차액 환불 대상 아님")
    void failedHasNoFinalShippingFee() throws Exception {
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000); // 목표 2명에 1명만 참여
        JsonNode order = orderAndPay(buyer("buyer1"), List.of(item(groupBuy, 1)));
        assertThat(groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy))).contains(GroupBuyStatus.FAILED);

        assertThat(reload(groupBuy).getFinalShippingFee()).isNull();
        assertThat(paymentService.findShippingRefundTargetIds()).isEmpty();
        Long target = paymentService.findRefundTargetIds().get(0);
        assertThat(paymentService.refundFailedGroupBuyItem(target, afterEnd(groupBuy))).isTrue();
        verify(tossPaymentsClient).cancel(eq(paymentKey(order)), anyString(), eq(22_000L), eq("refund-item-" + target));
    }

    @Test
    @DisplayName("S8. 확정 배송비는 이후 바뀌지 않는다: 다시 마감 불가, 구간 배송비는 JPA로 바꿔도 저장되지 않음(updatable=false)")
    void finalShippingFeeIsFixed() throws Exception {
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000);
        orderAndPay(buyer("buyer1"), List.of(item(groupBuy, 1)));
        setParticipantCount(groupBuy, 12);
        groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy));
        assertThat(reload(groupBuy).getFinalShippingFee()).isEqualTo(9_000);

        assertThat(groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy).plusDays(1))).isEmpty();
        GroupBuy closed = reload(groupBuy);
        assertThatThrownBy(closed::close).isInstanceOf(IllegalStateException.class);
        assertThat(closed.getFinalShippingFee()).isEqualTo(9_000);

        // 엔티티 값을 억지로 바꿔 저장해도 구간 배송비 열은 UPDATE 대상이 아니다
        transactionTemplate.executeWithoutResult(status -> {
            GroupBuy managed = groupBuyRepository.findById(groupBuy.getId()).orElseThrow();
            ReflectionTestUtils.setField(managed, "shippingFeeTier2", 1);
            ReflectionTestUtils.setField(managed, "shippingFeeTier1", 1);
        });
        assertThat(reload(groupBuy).getShippingFeeTiers()).isEqualTo(new ShippingFeeTiers(12_000, 9_000, 6_000));
    }

    @Test
    @DisplayName("S9. 확정 배송비보다 더 낸 참여자만 차액을 토스 부분 취소로 환불: 결제 PARTIAL_CANCELED, 주문 PAID, 환불 금액 표시")
    void refundShippingDifference() throws Exception {
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000);
        setParticipantCount(groupBuy, 8);
        Buyer early = buyer("early");
        JsonNode overpaid = orderAndPay(early, List.of(item(groupBuy, 1)));            // 9번째: 12,000원
        Buyer late = buyer("late");
        JsonNode exact = orderAndPay(late, List.of(item(groupBuy, 1)));                 // 10번째: 9,000원
        groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy));
        assertThat(reload(groupBuy).getFinalShippingFee()).isEqualTo(9_000);

        List<Long> targets = paymentService.findShippingRefundTargetIds();
        assertThat(targets).hasSize(1);
        Long itemId = targets.get(0);
        assertThat(paymentService.refundShippingDifference(itemId, afterEnd(groupBuy))).isTrue();

        verify(tossPaymentsClient).cancel(eq(paymentKey(overpaid)), anyString(), eq(3_000L),
                eq("shipping-refund-item-" + itemId));
        assertThat(orderStatus(overpaid)).isEqualTo(OrderStatus.PAID);
        assertThat(paymentStatus(overpaid)).isEqualTo(PaymentStatus.PARTIAL_CANCELED);
        assertThat(orderStatus(exact)).isEqualTo(OrderStatus.PAID);
        assertThat(paymentStatus(exact)).isEqualTo(PaymentStatus.DONE);
        assertThat(lastLog(overpaid)).satisfies(log -> {
            assertThat(log.getEvent()).isEqualTo(PaymentEvent.CANCEL);
            assertThat(log.getResultCode()).isEqualTo("SHIPPING_REFUND");
            assertThat(log.getOrderItemId()).isEqualTo(itemId);
        });
        mockMvc.perform(get("/api/orders/{id}", orderId(overpaid)).header(HttpHeaders.AUTHORIZATION, early.token()))
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.refundedAmount").value(3_000))
                .andExpect(jsonPath("$.data.items[0].shippingFee").value(12_000))
                .andExpect(jsonPath("$.data.items[0].shippingRefundAmount").value(3_000))
                .andExpect(jsonPath("$.data.payment.status").value("PARTIAL_CANCELED"));
    }

    @Test
    @DisplayName("S10. 확정 배송비보다 덜 낸 참여자(결제 뒤 인원 감소)는 추가 청구도, 환불도 없다")
    void underpaidIsNotCharged() throws Exception {
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000);
        setParticipantCount(groupBuy, 9);
        JsonNode order = orderAndPay(buyer("buyer1"), List.of(item(groupBuy, 1))); // 10번째: 9,000원
        setParticipantCount(groupBuy, 9); // 다른 참여자 취소로 9명
        groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy));

        assertThat(reload(groupBuy).getFinalShippingFee()).isEqualTo(12_000);
        assertThat(paymentService.findShippingRefundTargetIds()).isEmpty();
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.DONE);
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("S11. 차액 환불을 다시 실행해도 두 번 환불되지 않는다")
    void shippingRefundOnlyOnce() throws Exception {
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000);
        orderAndPay(buyer("buyer1"), List.of(item(groupBuy, 1))); // 12,000원
        setParticipantCount(groupBuy, 20);
        groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy));
        Long itemId = paymentService.findShippingRefundTargetIds().get(0);

        assertThat(paymentService.refundShippingDifference(itemId, afterEnd(groupBuy))).isTrue();
        assertThat(paymentService.refundShippingDifference(itemId, afterEnd(groupBuy).plusHours(1))).isFalse();
        assertThat(paymentService.findShippingRefundTargetIds()).isEmpty();
        verify(tossPaymentsClient, times(1)).cancel(anyString(), anyString(), eq(6_000L), anyString());
        assertThat(orderItemRepository.findById(itemId).orElseThrow().getShippingRefundAmount()).isEqualTo(6_000);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("S12. 차액 환불 실패: 롤백·FAIL 로그(주문 상품 ID), 10분 안에는 다시 시도 안 함, 5번 실패하면 ERROR 로그·대상에서 뺌")
    void shippingRefundRetryAndGiveUp(CapturedOutput output) throws Exception {
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000);
        JsonNode order = orderAndPay(buyer("buyer1"), List.of(item(groupBuy, 1)));
        setParticipantCount(groupBuy, 12);
        groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy));
        Long itemId = paymentService.findShippingRefundTargetIds().get(0);
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).cancel(anyString(), anyString(), any(), anyString());

        LocalDateTime now = LocalDateTime.now(clock);
        assertThatThrownBy(() -> paymentService.refundShippingDifference(itemId, now))
                .isInstanceOf(RefundFailedException.class);
        assertThat(orderItemRepository.findById(itemId).orElseThrow().getShippingRefundAmount()).isZero();
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.DONE);
        assertThat(lastLog(order)).satisfies(log -> {
            assertThat(log.getEvent()).isEqualTo(PaymentEvent.FAIL);
            assertThat(log.getResultCode()).isEqualTo("NETWORK_ERROR");
            assertThat(log.getOrderItemId()).isEqualTo(itemId);
        });
        assertThat(paymentService.refundShippingDifference(itemId, now.plusMinutes(5))).isFalse(); // 대기 중

        for (int attempt = 1; attempt < 5; attempt++) {
            LocalDateTime at = now.plusMinutes(11L * attempt);
            assertThat(paymentService.findShippingRefundTargetIds()).containsExactly(itemId);
            assertThatThrownBy(() -> paymentService.refundShippingDifference(itemId, at))
                    .isInstanceOf(RefundFailedException.class);
        }
        assertThat(paymentService.findShippingRefundTargetIds()).isEmpty();
        assertThat(output.getOut()).contains("[자동 환불 중단] 5번 실패");
        verify(tossPaymentsClient, times(5)).cancel(anyString(), anyString(), eq(3_000L),
                eq("shipping-refund-item-" + itemId));
    }

    @Test
    @DisplayName("S13. 장바구니 주문: 한 상품은 실패 전액 환불, 다른 상품은 차액 환불이면 결제 금액·상태가 맞는다")
    void cartOrderMixedRefunds() throws Exception {
        GroupBuy failing = openGroupBuy(3, 10);                   // 배송비 3,000원, 목표 미달로 실패
        GroupBuy tiered = tierGroupBuy(12_000, 9_000, 6_000);     // 12,000원 → 확정 9,000원
        Buyer buyer = buyer("buyer1");
        JsonNode order = orderAndPay(buyer, List.of(item(failing, 1), item(tiered, 1)));
        assertThat(order.get("totalPrice").asInt()).isEqualTo(13_000 + 22_000);
        setParticipantCount(tiered, 15);
        groupBuyStatusService.close(failing.getId(), afterEnd(failing));
        groupBuyStatusService.close(tiered.getId(), afterEnd(tiered));

        Long shippingItem = paymentService.findShippingRefundTargetIds().get(0);
        assertThat(paymentService.refundShippingDifference(shippingItem, afterEnd(tiered))).isTrue();
        Long failedItem = paymentService.findRefundTargetIds().get(0);
        assertThat(paymentService.refundFailedGroupBuyItem(failedItem, afterEnd(failing))).isTrue();

        verify(tossPaymentsClient).cancel(anyString(), anyString(), eq(3_000L), eq("shipping-refund-item-" + shippingItem));
        verify(tossPaymentsClient).cancel(anyString(), anyString(), eq(13_000L), eq("refund-item-" + failedItem));
        transactionTemplate.executeWithoutResult(status -> {
            Order saved = orderRepository.findById(orderId(order)).orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(OrderStatus.PAID);
            assertThat(saved.getRefundedAmount()).isEqualTo(16_000);
            assertThat(saved.getActiveAmount()).isEqualTo(19_000); // 남은 결제 금액 = 35,000 - 16,000
        });
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.PARTIAL_CANCELED);
    }

    @Test
    @DisplayName("S14. 구매 확정(CONFIRMED)한 주문도 차액 환불 대상이다")
    void confirmedOrderGetsShippingRefund() throws Exception {
        GroupBuy groupBuy = tierGroupBuy(12_000, 9_000, 6_000);
        Buyer buyer = buyer("buyer1");
        JsonNode order = orderAndPay(buyer, List.of(item(groupBuy, 1)));
        setParticipantCount(groupBuy, 10);
        groupBuyStatusService.close(groupBuy.getId(), afterEnd(groupBuy));
        deliver(groupBuy);
        purchaseConfirmRequest(buyer, order).andExpect(status().isOk());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.CONFIRMED);

        Long itemId = paymentService.findShippingRefundTargetIds().get(0);
        assertThat(paymentService.refundShippingDifference(itemId, LocalDateTime.now(clock))).isTrue();
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.PARTIAL_CANCELED);
    }

    @Test
    @DisplayName("S16. 기존 행 보정: 구간 배송비가 없으면 기존 1인 배송비로, SUCCESS인데 확정 배송비가 없으면 최종 인원 구간으로 채운다 "
            + "(기존 주문은 차액 환불 대상 아님, 두 번 돌려도 같음)")
    void backfillShippingTiers() throws Exception {
        GroupBuy legacy = openGroupBuy(3, 10); // 기존 1인 배송비 3,000원
        orderAndPay(buyer("buyer1"), List.of(item(legacy, 1)));
        GroupBuy free = openGroupBuy(3, 10);
        jdbcTemplate.update("update group_buy set shipping_fee_tier1 = 0, shipping_fee_tier2 = 0, shipping_fee_tier3 = 0"
                + " where group_buy_id = ?", legacy.getId());
        jdbcTemplate.update("update group_buy set shipping_fee_tier1 = 0, shipping_fee_tier2 = 0, shipping_fee_tier3 = 0,"
                + " total_shipping_fee = 0 where group_buy_id = ?", free.getId());
        jdbcTemplate.update("update group_buy set status = 'SUCCESS', participant_count = 12, final_shipping_fee = null"
                + " where group_buy_id = ?", legacy.getId());
        GroupBuy tiered = tierGroupBuy(12_000, 9_000, 6_000);
        jdbcTemplate.update("update group_buy set status = 'SUCCESS', participant_count = 12 where group_buy_id = ?",
                tiered.getId());

        assertThat(shippingTierBackfill.backfill()).isEqualTo(3); // 구간 1건(legacy) + 확정 2건(legacy, tiered)
        assertThat(reload(legacy).getShippingFeeTiers()).isEqualTo(ShippingFeeTiers.flat(3_000));
        assertThat(reload(legacy).getFinalShippingFee()).isEqualTo(3_000);
        assertThat(reload(free).getShippingFeeTiers()).isEqualTo(ShippingFeeTiers.flat(0));
        assertThat(reload(tiered).getFinalShippingFee()).isEqualTo(9_000);
        assertThat(paymentService.findShippingRefundTargetIds()).isEmpty();

        assertThat(shippingTierBackfill.backfill()).isZero();
        assertThat(reload(legacy).getFinalShippingFee()).isEqualTo(3_000);
    }

    // ===== 결제 대기·보상 미완료 정리 =====

    @Test
    @DisplayName("결제 대기 30분 지난 주문: 토스에 결제 없음(404) → CANCELED, 29분은 대상 아님, 이후 승인 요청은 409 PAYMENT_002 (토스 미호출)")
    void stalePendingOrderIsCanceled() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode stale = createOrder(buyer, List.of(item(groupBuy, 1)));
        JsonNode fresh = createOrder(buyer, List.of(item(groupBuy, 1)));
        LocalDateTime now = LocalDateTime.now(clock);
        setCreatedAt(stale, now.minusMinutes(31));
        setCreatedAt(fresh, now.minusMinutes(29));
        willThrow(tossNotFound()).given(tossPaymentsClient).getPaymentByOrderId(orderNumber(stale));

        assertThat(paymentCleanupService.findCleanupTargetIds(now)).containsExactly(orderId(stale));
        assertThat(paymentCleanupService.cleanUp(orderId(stale), now)).isTrue();

        assertThat(orderStatus(stale)).isEqualTo(OrderStatus.CANCELED);
        assertThat(orderStatus(fresh)).isEqualTo(OrderStatus.PENDING);
        assertThat(lastLog(stale)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.CANCEL, "PENDING_EXPIRED");
        assertThat(paymentCleanupService.findCleanupTargetIds(now)).isEmpty();
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());

        // 결제창에서 늦게 돌아온 승인 요청: 토스 승인을 부르지 않으므로 돈이 나가지 않는다
        confirmRequest(buyer, "pk-late", stale, stale.get("totalPrice").asInt())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_002"));
        verify(tossPaymentsClient, never()).confirm(eq("pk-late"), anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("결제 대기 주문인데 토스에 승인된 결제(DONE)가 있으면(승인 직후 서버 중단 등) 토스 취소 후 FAILED")
    void stalePendingWithApprovedTossPaymentIsCompensated() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        LocalDateTime now = LocalDateTime.now(clock);
        setCreatedAt(order, now.minusMinutes(31));
        given(tossPaymentsClient.getPaymentByOrderId(orderNumber(order)))
                .willReturn(tossDone("pk-lost", orderNumber(order), order.get("totalPrice").asLong()));

        assertThat(paymentCleanupService.cleanUp(orderId(order), now)).isTrue();

        verify(tossPaymentsClient).cancel(eq("pk-lost"), anyString(), isNull(), eq("compensate-" + orderNumber(order)));
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
        assertThat(lastLog(order)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.CANCEL, "CLEANUP_CANCELED");
        assertThat(paymentCleanupService.findCleanupTargetIds(now)).isEmpty();
        assertThat(reload(groupBuy).getCurrentCount()).isZero();
    }

    @Test
    @DisplayName("보상 취소 전 조회가 실패했던 FAILED 주문: 정리 때 orderId 조회로 DONE이면 취소하고 대상에서 빠진다")
    void failedOrderWithLookupFailureIsCompensatedLater() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).getPayment("pk-1");
        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt()).andExpect(status().isBadGateway());
        LocalDateTime now = LocalDateTime.now(clock);
        assertThat(paymentCleanupService.findCleanupTargetIds(now)).containsExactly(orderId(order));

        given(tossPaymentsClient.getPaymentByOrderId(orderNumber(order)))
                .willReturn(tossDone("pk-1", orderNumber(order), order.get("totalPrice").asLong()));
        assertThat(paymentCleanupService.cleanUp(orderId(order), now)).isTrue();

        verify(tossPaymentsClient).cancel(eq("pk-1"), anyString(), isNull(), eq("compensate-" + orderNumber(order)));
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.FAILED);
        assertThat(paymentCleanupService.findCleanupTargetIds(now)).isEmpty();
    }

    @Test
    @DisplayName("보상 취소가 실패했던 FAILED 주문: 토스에 승인된 결제가 없으면(404) 취소 없이 확인 완료(NOTHING_TO_CANCEL)")
    void failedOrderWithCancelFailureAndNoTossPayment() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());
        given(tossPaymentsClient.getPayment("pk-1"))
                .willReturn(tossDone("pk-1", orderNumber(order), order.get("totalPrice").asLong()));
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).cancel(anyString(), anyString(), any(), anyString());
        confirmRequest(buyer, "pk-1", order, order.get("totalPrice").asInt()).andExpect(status().isBadGateway());
        assertThat(lastLog(order).getResultCode()).isEqualTo("COMPENSATION_CANCEL_FAILED");
        LocalDateTime now = LocalDateTime.now(clock);

        willThrow(tossNotFound()).given(tossPaymentsClient).getPaymentByOrderId(orderNumber(order));
        assertThat(paymentCleanupService.cleanUp(orderId(order), now)).isTrue();

        assertThat(lastLog(order)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.CANCEL, "NOTHING_TO_CANCEL");
        assertThat(paymentCleanupService.findCleanupTargetIds(now)).isEmpty();
        verify(tossPaymentsClient, times(1)).cancel(anyString(), anyString(), any(), anyString()); // 처음 보상 시도 1번뿐
    }

    @Test
    @DisplayName("정리 대상 아님: 다른 주문의 결제 키라 보상을 건너뛴 FAILED 주문(COMPENSATION_SKIPPED), 결제 완료 주문")
    void cleanupTargetsExcludeSkippedAndPaid() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode first = orderAndPay(buyer, List.of(item(groupBuy, 1)));
        JsonNode second = createOrder(buyer, List.of(item(groupBuy, 1)));
        willThrow(new TossPaymentsException(500, "HTTP_500", SERVER_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).confirm(anyString(), anyString(), anyLong(), anyString());
        given(tossPaymentsClient.getPayment(paymentKey(first)))
                .willReturn(tossDone(paymentKey(first), orderNumber(first), first.get("totalPrice").asLong()));
        confirmRequest(buyer, paymentKey(first), second, second.get("totalPrice").asInt())
                .andExpect(status().isBadGateway());
        LocalDateTime now = LocalDateTime.now(clock);
        setCreatedAt(first, now.minusHours(1));

        assertThat(paymentCleanupService.findCleanupTargetIds(now)).isEmpty();
        assertThat(paymentCleanupService.cleanUp(orderId(first), now)).isFalse();
        assertThat(orderStatus(first)).isEqualTo(OrderStatus.PAID);
    }

    @Test
    @DisplayName("토스에 DONE 결제가 있어도 그 결제의 주문 번호가 다르면 취소하지 않고 CLEANUP_FAILED")
    void cleanupDoesNotCancelOtherOrdersPayment() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        LocalDateTime now = LocalDateTime.now(clock);
        setCreatedAt(order, now.minusMinutes(31));
        given(tossPaymentsClient.getPaymentByOrderId(orderNumber(order)))
                .willReturn(tossDone("pk-other", "ORD-OTHER", 13_000L));

        assertThat(paymentCleanupService.cleanUp(orderId(order), now)).isFalse();

        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PENDING);
        assertThat(lastLog(order)).extracting(PaymentLog::getEvent, PaymentLog::getResultCode)
                .containsExactly(PaymentEvent.FAIL, "CLEANUP_FAILED");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("정리가 5번 실패하면(토스 조회 실패) ERROR 로그를 남기고 대상에서 뺀다. 주문은 그대로")
    void cleanupGivesUpAfterMaxAttempts(CapturedOutput output) throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(buyer, List.of(item(groupBuy, 1)));
        LocalDateTime now = LocalDateTime.now(clock);
        setCreatedAt(order, now.minusMinutes(31));
        willThrow(new TossPaymentsException(0, "NETWORK_ERROR", NETWORK_ERROR_MESSAGE, true))
                .given(tossPaymentsClient).getPaymentByOrderId(anyString());

        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(paymentCleanupService.findCleanupTargetIds(now)).containsExactly(orderId(order));
            assertThat(paymentCleanupService.cleanUp(orderId(order), now)).isFalse();
        }

        assertThat(output).contains("[결제 정리 중단] 5번 실패해", orderNumber(order));
        assertThat(paymentCleanupService.findCleanupTargetIds(now)).isEmpty();
        assertThat(paymentCleanupService.cleanUp(orderId(order), now)).isFalse();
        verify(tossPaymentsClient, times(5)).getPaymentByOrderId(orderNumber(order));
        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    @DisplayName("남의 주문은 조회·취소·결제 불가 403 ORDER_004, 없는 주문 404 ORDER_001, 토큰 없으면 401")
    void accessControl() throws Exception {
        Buyer owner = buyer("owner1");
        Buyer other = buyer("other1");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        JsonNode order = createOrder(owner, List.of(item(groupBuy, 1)));

        mockMvc.perform(get("/api/orders/{orderId}", orderId(order)).header(HttpHeaders.AUTHORIZATION, other.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORDER_004"));
        cancelRequest(other, order)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORDER_004"));
        confirmRequest(other, "pk-x", order, order.get("totalPrice").asInt())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORDER_004"));
        mockMvc.perform(get("/api/orders/{orderId}", orderId(order) + 1_000)
                        .header(HttpHeaders.AUTHORIZATION, owner.token()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_001"));
        mockMvc.perform(get("/api/orders/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));

        assertThat(orderStatus(order)).isEqualTo(OrderStatus.PENDING); // 남의 요청으로 바뀌지 않는다
        verify(tossPaymentsClient, never()).confirm(anyString(), anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("주문 입력 검증: 같은 공동구매 중복·수량 0·빈 목록·전화번호 400, 수량 초과 409 ORDER_002, 시작 전 400 GROUP_BUY_004, 없는 공동구매 404")
    void createOrderValidation() throws Exception {
        Buyer buyer = buyer("buyer1");
        GroupBuy groupBuy = openGroupBuy(3, 5);
        LocalDateTime now = LocalDateTime.now(clock);
        GroupBuy notStarted = groupBuyRepository.save(GroupBuy.create(product, "미국", ITEM_PRICE, TOTAL_SHIPPING_FEE,
                12_000,
                ShippingFeeTiers.flat((TOTAL_SHIPPING_FEE + 3 - 1) / 3), 3, 5, 1, now.plusDays(1), now.plusDays(2)));

        createOrderRequest(buyer, List.of(item(groupBuy, 1), item(groupBuy, 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        createOrderRequest(buyer, List.of(item(groupBuy, 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        createOrderRequest(buyer, List.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        createOrderRequest(buyer, List.of(item(groupBuy, 6)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_002"));
        createOrderRequest(buyer, List.of(item(notStarted, 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_004"));
        createOrderRequest(buyer, List.of(Map.of("groupBuyId", 999_999L, "quantity", 1)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_001"));
        mockMvc.perform(post("/api/orders").header(HttpHeaders.AUTHORIZATION, buyer.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("items", List.of(item(groupBuy, 1)), "receiverName", "홍길동",
                                "receiverPhone", "12345", "address", "서울"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));

        assertThat(orderRepository.count()).isZero();
    }

    @Test
    @DisplayName("내 주문 목록: 내 주문만 최근 순으로, 페이지 정보 포함")
    void myOrders() throws Exception {
        Buyer buyer = buyer("buyer1");
        Buyer other = buyer("buyer2");
        GroupBuy groupBuy = openGroupBuy(3, 10);
        createOrder(buyer, List.of(item(groupBuy, 1)));
        JsonNode latest = createOrder(buyer, List.of(item(groupBuy, 2)));
        createOrder(other, List.of(item(groupBuy, 1)));

        mockMvc.perform(get("/api/orders/me").header(HttpHeaders.AUTHORIZATION, buyer.token()).param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.hasNext").value(true))
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].orderId").value(orderId(latest)))
                .andExpect(jsonPath("$.data.content[0].itemCount").value(1))
                .andExpect(jsonPath("$.data.content[0].thumbnailUrl").value(THUMBNAIL_URL));
    }

    // ===== 도우미 =====

    private record Buyer(Member member, String token) {
        Long id() {
            return member.getId();
        }
    }

    private void cleanUp() {
        paymentLogRepository.deleteAllInBatch();
        paymentRepository.deleteAllInBatch();
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        cartItemRepository.deleteAllInBatch();
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    private Buyer buyer(String nickname) throws Exception {
        String email = nickname + "@test.com";
        Member member = memberRepository.save(Member.createUser(email, passwordEncoder.encode(PASSWORD), "홍길동",
                nickname, "010-1234-5678"));
        return new Buyer(member, login(email));
    }

    private String admin() throws Exception {
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        return login("admin@test.com");
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return "Bearer " + data(result).get("accessToken").asText();
    }

    /** 모집 중인 공동구매. 단가 10,000원, 배송비 총액 9,000원 → 1인당 배송비 = ceil(9,000 ÷ 목표 인원) */
    private GroupBuy openGroupBuy(int targetCount, int maxCount) {
        LocalDateTime now = LocalDateTime.now(clock);
        return groupBuyRepository.save(GroupBuy.create(product, "미국", ITEM_PRICE, TOTAL_SHIPPING_FEE, 12_000,
                ShippingFeeTiers.flat((TOTAL_SHIPPING_FEE + targetCount - 1) / targetCount),
                targetCount, maxCount, GroupBuy.maxAllowedPerMember(maxCount, targetCount),
                now.minusDays(1), now.plusDays(1)));
    }

    /** 마감 시각을 방금 전으로 옮긴다 (마감 시각이 지난 상황 흉내) */
    private void moveEndAtToPast(GroupBuy groupBuy) {
        jdbcTemplate.update("update group_buy set end_at = ? where group_buy_id = ?",
                LocalDateTime.now(clock).minusSeconds(1), groupBuy.getId());
    }

    /** 스케줄러가 마감 처리를 하는 시점 (마감 시각 1분 뒤) */
    private static LocalDateTime afterEnd(GroupBuy groupBuy) {
        return groupBuy.getEndAt().plusMinutes(1);
    }

    /** 배송 단계를 배송 완료까지 진행 (목표 달성 마감 후) */
    private void deliver(GroupBuy groupBuy) {
        groupBuyStatusService.changeShippingStatus(groupBuy.getId(), ShippingStatus.READY);
        groupBuyStatusService.changeShippingStatus(groupBuy.getId(), ShippingStatus.SHIPPING);
        groupBuyStatusService.changeShippingStatus(groupBuy.getId(), ShippingStatus.DELIVERED);
    }

    private static Map<String, Object> item(GroupBuy groupBuy, int quantity) {
        return Map.of("groupBuyId", groupBuy.getId(), "quantity", quantity);
    }

    private ResultActions createOrderRequest(Buyer buyer, List<Map<String, Object>> items) throws Exception {
        return mockMvc.perform(post("/api/orders").header(HttpHeaders.AUTHORIZATION, buyer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("items", items, "receiverName", "홍길동", "receiverPhone", "010-1234-5678",
                        "address", "서울특별시 중구 세종대로 110"))));
    }

    /** 주문 생성 (PENDING). 응답의 data를 돌려준다 */
    private JsonNode createOrder(Buyer buyer, List<Map<String, Object>> items) throws Exception {
        return data(createOrderRequest(buyer, items).andExpect(status().isCreated()).andReturn());
    }

    private ResultActions confirmRequest(Buyer buyer, String paymentKey, JsonNode order, int amount) throws Exception {
        return mockMvc.perform(post("/api/payments/confirm").header(HttpHeaders.AUTHORIZATION, buyer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("paymentKey", paymentKey, "orderId", orderNumber(order), "amount", amount))));
    }

    /** 승인 요청 본문을 그대로 보낸다 (입력값 검증용) */
    private ResultActions rawConfirm(Buyer buyer, Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/payments/confirm").header(HttpHeaders.AUTHORIZATION, buyer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    /** 주문을 만들고 결제 승인까지 (PAID). paymentKey는 "pk-" + 주문 번호 */
    private JsonNode orderAndPay(Buyer buyer, List<Map<String, Object>> items) throws Exception {
        JsonNode order = createOrder(buyer, items);
        confirmRequest(buyer, paymentKey(order), order, order.get("totalPrice").asInt()).andExpect(status().isOk());
        return order;
    }

    private ResultActions cancelRequest(Buyer buyer, JsonNode order) throws Exception {
        return mockMvc.perform(post("/api/orders/{orderId}/cancel", orderId(order))
                .header(HttpHeaders.AUTHORIZATION, buyer.token()));
    }

    private ResultActions purchaseConfirmRequest(Buyer buyer, JsonNode order) throws Exception {
        return mockMvc.perform(post("/api/orders/{orderId}/confirm", orderId(order))
                .header(HttpHeaders.AUTHORIZATION, buyer.token()));
    }

    private ResultActions shippingRequest(String token, GroupBuy groupBuy, String shippingStatus) throws Exception {
        return mockMvc.perform(patch("/api/admin/group-buys/{groupBuyId}/shipping-status", groupBuy.getId())
                .header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("shippingStatus", shippingStatus))));
    }

    private ResultActions withdrawRequest(Buyer buyer) throws Exception {
        return mockMvc.perform(delete("/api/members/me").header(HttpHeaders.AUTHORIZATION, buyer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("password", PASSWORD))));
    }

    /** 공동구매 등록 API (관리자) 구간 배송비만 바꿔 가며. tier1이 null이면 본문에서 뺀다 */
    private ResultActions createTierGroupBuyRequest(String adminToken, Integer tier1, int tier2, int tier3)
            throws Exception {
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        Map<String, Object> body = new HashMap<>();
        body.put("productId", product.getId());
        body.put("originCountry", "미국");
        body.put("itemPrice", ITEM_PRICE);
        body.put("totalShippingFee", TOTAL_SHIPPING_FEE);
        body.put("soloShippingFee", 12_000);
        if (tier1 != null) {
            body.put("shippingFeeTier1", tier1);
        }
        body.put("shippingFeeTier2", tier2);
        body.put("shippingFeeTier3", tier3);
        body.put("targetCount", 2);
        body.put("maxCount", 100);
        body.put("maxPerMember", 50);
        body.put("startAt", now.minusHours(1).toString());
        body.put("endAt", now.plusDays(1).toString());
        return mockMvc.perform(post("/api/admin/group-buys").header(HttpHeaders.AUTHORIZATION, adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(json(body)));
    }

    /** 인원 구간별 배송비가 있는 모집 중 공동구매 (목표 2명, 한정 100개, 1인 최대 50개, 개별 배송비 12,000원) */
    private GroupBuy tierGroupBuy(int tier1, int tier2, int tier3) {
        LocalDateTime now = LocalDateTime.now(clock);
        return groupBuyRepository.save(GroupBuy.create(product, "미국", ITEM_PRICE, TOTAL_SHIPPING_FEE, 12_000,
                new ShippingFeeTiers(tier1, tier2, tier3), 2, 100, 50, now.minusDays(1), now.plusDays(1)));
    }

    /** 참여 인원을 JDBC로 직접 바꾼다 (다른 회원들이 참여·취소한 상황 흉내) */
    private void setParticipantCount(GroupBuy groupBuy, int participantCount) {
        jdbcTemplate.update("update group_buy set participant_count = ? where group_buy_id = ?",
                participantCount, groupBuy.getId());
    }

    /** 공동구매 등록 API (관리자). maxPerMember가 null이면 본문에서 뺀다 */
    private ResultActions createGroupBuyRequest(String adminToken, int targetCount, int maxCount,
                                                Integer maxPerMember) throws Exception {
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        Map<String, Object> body = new HashMap<>();
        body.put("productId", product.getId());
        body.put("originCountry", "미국");
        body.put("itemPrice", ITEM_PRICE);
        body.put("totalShippingFee", TOTAL_SHIPPING_FEE);
        body.put("soloShippingFee", 12_000);
        int perPersonShippingFee = (TOTAL_SHIPPING_FEE + targetCount - 1) / targetCount;
        body.put("shippingFeeTier1", perPersonShippingFee);
        body.put("shippingFeeTier2", perPersonShippingFee);
        body.put("shippingFeeTier3", perPersonShippingFee);
        body.put("targetCount", targetCount);
        body.put("maxCount", maxCount);
        if (maxPerMember != null) {
            body.put("maxPerMember", maxPerMember);
        }
        body.put("startAt", now.minusHours(1).toString());
        body.put("endAt", now.plusDays(1).toString());
        return mockMvc.perform(post("/api/admin/group-buys").header(HttpHeaders.AUTHORIZATION, adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(json(body)));
    }

    private ResultActions addCartRequest(Buyer buyer, GroupBuy groupBuy, int quantity) throws Exception {
        return mockMvc.perform(post("/api/cart-items").header(HttpHeaders.AUTHORIZATION, buyer.token())
                .contentType(MediaType.APPLICATION_JSON).content(json(item(groupBuy, quantity))));
    }

    /** 1인당 최대 구매 수량을 JDBC로 직접 바꾼다 (등록 규칙 밖의 값·제한 이전 데이터를 흉내 낼 때) */
    private void setMaxPerMember(GroupBuy groupBuy, int maxPerMember) {
        jdbcTemplate.update("update group_buy set max_per_member = ? where group_buy_id = ?",
                maxPerMember, groupBuy.getId());
    }

    private GroupBuy reload(GroupBuy groupBuy) {
        return groupBuyRepository.findById(groupBuy.getId()).orElseThrow();
    }

    private OrderStatus orderStatus(JsonNode order) {
        return orderRepository.findById(orderId(order)).orElseThrow().getStatus();
    }

    private PaymentStatus paymentStatus(JsonNode order) {
        return paymentRepository.findByOrderId(orderId(order)).orElseThrow().getStatus();
    }

    private List<PaymentEvent> events(JsonNode order) {
        return paymentLogRepository.findByOrderIdOrderByIdAsc(orderId(order)).stream()
                .map(PaymentLog::getEvent)
                .toList();
    }

    private PaymentLog lastLog(JsonNode order) {
        List<PaymentLog> logs = paymentLogRepository.findByOrderIdOrderByIdAsc(orderId(order));
        return logs.get(logs.size() - 1);
    }

    private static Long orderId(JsonNode order) {
        return order.get("orderId").asLong();
    }

    /** 주문 생성 시각을 바꾼다 (created_at은 JPA Auditing이 시스템 시각으로 채워서 Clock으로 조절할 수 없다) */
    private void setCreatedAt(JsonNode order, LocalDateTime createdAt) {
        jdbcTemplate.update("update orders set created_at = ? where order_id = ?", createdAt, orderId(order));
    }

    /** 토스 orderId 조회에서 승인된 결제가 없을 때의 응답 (404 NOT_FOUND_PAYMENT) */
    private static TossPaymentsException tossNotFound() {
        return new TossPaymentsException(404, "NOT_FOUND_PAYMENT", "존재하지 않는 결제 정보 입니다.", false);
    }

    private static String orderNumber(JsonNode order) {
        return order.get("orderNumber").asText();
    }

    private static String paymentKey(JsonNode order) {
        return "pk-" + orderNumber(order);
    }

    private static TossPaymentResponse tossDone(String paymentKey, String orderId, long amount) {
        OffsetDateTime now = OffsetDateTime.now();
        return new TossPaymentResponse(paymentKey, orderId, "에어팟 맥스", "DONE", "카드", amount, amount, now, now);
    }

    private static TossPaymentResponse tossCanceled(String paymentKey) {
        OffsetDateTime now = OffsetDateTime.now();
        return new TossPaymentResponse(paymentKey, null, "에어팟 맥스", "CANCELED", "카드", null, 0L, now, now);
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
