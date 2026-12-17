package com.shop.flow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.order.service.GroupBuyStatusService;
import com.shop.domain.payment.client.TossPaymentResponse;
import com.shop.domain.payment.client.TossPaymentsClient;
import com.shop.domain.payment.service.PaymentService;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.support.MutableClock;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 회원가입부터 리뷰까지 전체 흐름 통합 테스트.
 * 화면에서 하는 순서대로 실제 API를 부른다. API로 할 수 없는 단계만 아래처럼 대신한다.
 * - 카테고리·상품 등록: 관리자 등록 API가 아직 없어 저장소로 직접 만든다.
 * - 공동구매 마감: API가 아니라 스케줄러가 하는 일이라, 스케줄러가 부르는 서비스 메서드를 직접 부른다. (test 프로필은 스케줄러 꺼짐)
 * - 토스 결제: 주문·결제 테스트와 같이 TossPaymentsClient를 Mockito로 대신한다. (실제 결제 요청은 나가지 않음)
 * 시간: 공통 시계(TestClockConfig의 MutableClock)를 실제 현재 시각까지 맞춘 뒤 advance()로 움직인다.
 * (주문·결제·배송도 공통 시계를 쓴다. 다만 생성 시각(@CreatedDate)·JWT 만료는 시스템 시각이라,
 *  고정된 날짜에서 시작하는 공통 시계를 실제 현재 시각에 맞춰 둬야 둘이 어긋나지 않는다)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class PurchaseFlowIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final int ITEM_PRICE = 45_000;
    private static final int TOTAL_SHIPPING_FEE = 20_000;
    private static final int TARGET_COUNT = 2;
    /** 구간 배송비 흐름: 혼자 20,000 / 10명 미만 12,000 / 20명 이상 8,000 */
    private static final int TIER_SOLO_FEE = 20_000;
    private static final int TIER1_FEE = 12_000;
    private static final int TIER3_FEE = 8_000;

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
    MutableClock clock;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    GroupBuyRepository groupBuyRepository;

    @Autowired
    GroupBuyStatusService groupBuyStatusService;

    @Autowired
    PaymentService paymentService;

    @BeforeEach
    void setUp() {
        cleanUp();
        alignClockWithSystemTime();
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong(), anyString()))
                .willAnswer(invocation -> tossDone(invocation.getArgument(0), invocation.getArgument(1),
                        invocation.<Long>getArgument(2)));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("관리자 등록 → 회원가입·로그인 → 조회 → 장바구니 → 주문 → 결제 → 마감 → 배송 완료 → 구매 확정 → 리뷰 → 평점 갱신")
    void fullPurchaseFlow() throws Exception {
        // ===== 1. 관리자: 카테고리·상품 등록 (등록 API 없음 → 저장소로 직접), 공동구매 등록 (API) =====
        String adminToken = adminLogin();
        Category category = categoryRepository.save(Category.create("흐름테스트"));
        Product product = productRepository.save(
                Product.create(category, "한정판 피규어", "흐름 테스트 상품", null, ItemCondition.NEW));

        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime endAt = now.plusDays(1);
        int perPersonShippingFee = TOTAL_SHIPPING_FEE / TARGET_COUNT; // 세 구간 같은 배송비
        Map<String, Object> groupBuyBody = new HashMap<>(Map.of(
                "productId", product.getId(), "originCountry", "일본", "itemPrice", ITEM_PRICE,
                "totalShippingFee", TOTAL_SHIPPING_FEE, "soloShippingFee", 15_000,
                "targetCount", TARGET_COUNT, "maxCount", 10, "maxPerMember", 5,
                "startAt", now.minusHours(1).toString(), "endAt", endAt.toString()));
        groupBuyBody.putAll(Map.of("shippingFeeTier1", perPersonShippingFee, "shippingFeeTier2", perPersonShippingFee,
                "shippingFeeTier3", perPersonShippingFee));
        MvcResult created = perform(post("/api/admin/group-buys"), adminToken, groupBuyBody)
                .andExpect(status().isCreated())
                .andReturn();
        long groupBuyId = data(created).asLong();

        // ===== 2. 회원: 가입 → 로그인 (목표 인원 2명이라 두 명이 참여) =====
        String buyer = signupAndLogin("flow-buyer@test.com", "흐름구매자");
        String friend = signupAndLogin("flow-friend@test.com", "흐름친구");

        // ===== 3. 비회원으로 상품 목록·상세, 공동구매 상세 조회 =====
        JsonNode list = data(mockMvc.perform(get("/api/products").param("categoryId", category.getId().toString()))
                .andExpect(status().isOk()).andReturn());
        assertThat(list.get("content")).hasSize(1);
        JsonNode card = list.get("content").get(0);
        assertThat(card.get("productId").asLong()).isEqualTo(product.getId());
        assertThat(card.get("groupBuy").get("groupBuyId").asLong()).isEqualTo(groupBuyId);
        assertThat(card.get("groupBuy").get("status").asText()).isEqualTo("OPEN");

        mockMvc.perform(get("/api/products/{productId}", product.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("한정판 피규어"))
                .andExpect(jsonPath("$.data.reviewCount").value(0));
        mockMvc.perform(get("/api/group-buys/{groupBuyId}", groupBuyId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OPEN"));

        // ===== 4. 장바구니 담기 → 조회 =====
        perform(post("/api/cart-items"), buyer, Map.of("groupBuyId", groupBuyId, "quantity", 2))
                .andExpect(status().isCreated());
        JsonNode cart = data(perform(get("/api/cart-items"), buyer, null).andExpect(status().isOk()).andReturn());
        assertThat(cart.get("items")).hasSize(1);
        assertThat(cart.get("items").get(0).get("groupBuyId").asLong()).isEqualTo(groupBuyId);

        // ===== 5. 주문 생성 (PENDING) → 6. 결제 승인 (PAID, 장바구니 비움) =====
        JsonNode order = orderAndPay(buyer, groupBuyId, 2);
        orderAndPay(friend, groupBuyId, 1);
        verify(tossPaymentsClient, times(2)).confirm(anyString(), anyString(), anyLong(), anyString());

        JsonNode emptyCart = data(perform(get("/api/cart-items"), buyer, null).andReturn());
        assertThat(emptyCart.get("items")).isEmpty();
        mockMvc.perform(get("/api/group-buys/{groupBuyId}", groupBuyId))
                .andExpect(jsonPath("$.data.participantCount").value(TARGET_COUNT));

        // ===== 7. 공동구매 마감 (스케줄러 몫): 마감 시각 뒤로 시계를 옮겨 마감 → 목표 달성 SUCCESS =====
        clock.advance(Duration.ofDays(1).plusMinutes(1));
        assertThat(groupBuyStatusService.close(groupBuyId, LocalDateTime.now(clock)))
                .contains(GroupBuyStatus.SUCCESS);

        // 배송 완료 전에는 구매 확정 불가 (409 ORDER_006)
        perform(post("/api/orders/{orderId}/confirm", orderId(order)), buyer, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_006"));

        // ===== 8. 관리자: 배송 준비 → 배송 중 → 배송 완료 =====
        for (String shippingStatus : List.of("READY", "SHIPPING", "DELIVERED")) {
            perform(patch("/api/admin/group-buys/{groupBuyId}/shipping-status", groupBuyId), adminToken,
                    Map.of("shippingStatus", shippingStatus))
                    .andExpect(status().isOk());
        }

        // ===== 9. 구매 확정 (CONFIRMED) =====
        JsonNode confirmed = data(perform(post("/api/orders/{orderId}/confirm", orderId(order)), buyer, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andReturn());
        long orderItemId = confirmed.get("items").get(0).get("orderItemId").asLong();
        assertThat(confirmed.get("items").get(0).get("shippingStatus").asText()).isEqualTo("DELIVERED");

        // ===== 10. 리뷰 작성 =====
        perform(post("/api/reviews"), buyer, Map.of("orderItemId", orderItemId, "productId", product.getId(),
                "rating", 4, "content", "포장이 꼼꼼했어요"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data").isNumber());

        // ===== 11. 상품 평점·리뷰 수 갱신 (상세·목록·리뷰 목록 모두 비회원으로) =====
        mockMvc.perform(get("/api/products/{productId}", product.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avgRating").value(4.0))
                .andExpect(jsonPath("$.data.reviewCount").value(1));
        JsonNode afterReview = data(mockMvc.perform(get("/api/products")
                .param("categoryId", category.getId().toString())).andReturn()).get("content").get(0);
        assertThat(afterReview.get("avgRating").asDouble()).isEqualTo(4.0);
        assertThat(afterReview.get("reviewCount").asInt()).isEqualTo(1);
        mockMvc.perform(get("/api/products/{productId}/reviews", product.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].rating").value(4))
                .andExpect(jsonPath("$.data.content[0].nickname").value("흐름구매자"));
    }

    @Test
    @DisplayName("구간 배송비가 다른 공동구매: 주문·결제 → 성사(확정 배송비 하락) → 차액 환불 → 배송 완료 → 구매 확정 → 리뷰, "
            + "절감액(savingAmount)이 환불 전후·주문·리뷰에서 모두 같다")
    void tieredShippingRefundFlowKeepsSavingAmount() throws Exception {
        // 토스 부분 취소도 가짜로 (차액 환불은 실제 PaymentService.refundShippingDifference를 거친다)
        given(tossPaymentsClient.cancel(anyString(), anyString(), any(), anyString()))
                .willAnswer(invocation -> tossCanceled(invocation.getArgument(0)));

        // ===== 1. 관리자: 상품 등록(저장소), 구간 배송비가 다른 공동구매 등록(API) =====
        // 1인 배송비: 10명 미만 12,000 / 10~19명 10,000 / 20명 이상 8,000, 혼자 살 때 20,000
        String adminToken = adminLogin();
        Category category = categoryRepository.save(Category.create("구간흐름테스트"));
        Product product = productRepository.save(
                Product.create(category, "구간 배송비 피규어", "흐름 테스트 상품", null, ItemCondition.NEW));
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        Map<String, Object> groupBuyBody = new HashMap<>(Map.of(
                "productId", product.getId(), "originCountry", "일본", "itemPrice", ITEM_PRICE,
                "totalShippingFee", 160_000, "soloShippingFee", TIER_SOLO_FEE,
                "targetCount", TARGET_COUNT, "maxCount", 60, "maxPerMember", 5,
                "startAt", now.minusHours(1).toString(), "endAt", now.plusDays(1).toString()));
        groupBuyBody.putAll(Map.of("shippingFeeTier1", TIER1_FEE, "shippingFeeTier2", 10_000,
                "shippingFeeTier3", TIER3_FEE));
        long groupBuyId = data(perform(post("/api/admin/group-buys"), adminToken, groupBuyBody)
                .andExpect(status().isCreated()).andReturn()).asLong();

        // ===== 2. 회원 2명 주문·결제 (API): 1·2번째 참여자라 둘 다 10명 미만 구간 12,000원 =====
        String buyer = signupAndLogin("tier-buyer@test.com", "구간구매자");
        String friend = signupAndLogin("tier-friend@test.com", "구간친구");
        JsonNode order = orderAndPay(buyer, groupBuyId, 2);
        orderAndPay(friend, groupBuyId, 1);

        JsonNode openItem = myFirstOrderItem(buyer);
        assertThat(openItem.get("shippingFee").asInt()).isEqualTo(TIER1_FEE);
        assertThat(openItem.get("groupBuyStatus").asText()).isEqualTo("OPEN");
        // 모집 중: 낸 배송비 기준 예상값
        assertThat(openItem.get("savingAmount").asInt()).isEqualTo(TIER_SOLO_FEE - TIER1_FEE);

        // ===== 3. 마감 (스케줄러 몫) → 성사, 확정 배송비 8,000원 =====
        // 다른 참여자 18명은 API로 만들지 않고 인원만 올린다 (OrderPaymentIntegrationTest S9와 같은 방식)
        jdbcTemplate.update("update group_buy set participant_count = 20 where group_buy_id = ?", groupBuyId);
        clock.advance(Duration.ofDays(1).plusMinutes(1));
        assertThat(groupBuyStatusService.close(groupBuyId, LocalDateTime.now(clock)))
                .contains(GroupBuyStatus.SUCCESS);
        assertThat(groupBuyRepository.findById(groupBuyId).orElseThrow().getFinalShippingFee()).isEqualTo(TIER3_FEE);

        // 환불 전: 확정 배송비 기준 절감액
        JsonNode beforeRefund = myFirstOrderItem(buyer);
        assertThat(beforeRefund.get("shippingRefundAmount").asInt()).isZero();
        int savingBeforeRefund = beforeRefund.get("savingAmount").asInt();
        assertThat(savingBeforeRefund).isEqualTo(TIER_SOLO_FEE - TIER3_FEE);

        // ===== 4. 차액 환불 (스케줄러 몫): 실제 PaymentService를 거치고 토스만 가짜 =====
        List<Long> refundTargets = paymentService.findShippingRefundTargetIds();
        assertThat(refundTargets).hasSize(2); // 두 회원 모두 12,000원을 냈다
        for (Long orderItemId : refundTargets) {
            assertThat(paymentService.refundShippingDifference(orderItemId, LocalDateTime.now(clock))).isTrue();
        }
        verify(tossPaymentsClient, times(2)).cancel(anyString(), anyString(), eq((long) (TIER1_FEE - TIER3_FEE)),
                anyString());

        // 확인 1·2: 환불 후에도 절감액이 같고, 환불액 = 낸 배송비 - 확정 배송비 (수량 2개여도 1인 1회)
        JsonNode afterRefund = myFirstOrderItem(buyer);
        assertThat(afterRefund.get("shippingRefundAmount").asInt()).isEqualTo(TIER1_FEE - TIER3_FEE);
        assertThat(afterRefund.get("savingAmount").asInt()).isEqualTo(savingBeforeRefund);

        // ===== 5. 배송 완료 → 구매 확정 =====
        for (String shippingStatus : List.of("READY", "SHIPPING", "DELIVERED")) {
            perform(patch("/api/admin/group-buys/{groupBuyId}/shipping-status", groupBuyId), adminToken,
                    Map.of("shippingStatus", shippingStatus))
                    .andExpect(status().isOk());
        }
        JsonNode confirmed = data(perform(post("/api/orders/{orderId}/confirm", orderId(order)), buyer, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andReturn());
        JsonNode confirmedItem = confirmed.get("items").get(0);
        long orderItemId = confirmedItem.get("orderItemId").asLong();
        assertThat(confirmedItem.get("savingAmount").asInt()).isEqualTo(savingBeforeRefund);

        // ===== 6. 리뷰 작성 =====
        perform(post("/api/reviews"), buyer, Map.of("orderItemId", orderItemId, "productId", product.getId(),
                "rating", 5, "content", "배송비 차액도 돌려받았어요"))
                .andExpect(status().isCreated());

        // 확인 3: 리뷰 목록(비회원)과 내 리뷰 목록의 절감액 = 주문 응답의 절감액
        int orderSaving = myFirstOrderItem(buyer).get("savingAmount").asInt();
        mockMvc.perform(get("/api/products/{productId}/reviews", product.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].nickname").value("구간구매자"))
                .andExpect(jsonPath("$.data.content[0].savingAmount").value(orderSaving));
        perform(get("/api/reviews/me"), buyer, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].orderItemId").value(orderItemId))
                .andExpect(jsonPath("$.data.content[0].savingAmount").value(orderSaving));
        assertThat(orderSaving).isEqualTo(savingBeforeRefund);
    }

    // ===== 도우미 =====

    /**
     * 공통 시계가 실제 현재 시각보다 뒤처져 있으면 현재 시각까지 앞으로 보낸다.
     * (기간 검사는 모두 공통 시계를 쓰지만, 생성 시각(@CreatedDate)·JWT 만료는 시스템 시각이라 둘을 맞춰 둔다)
     */
    private void alignClockWithSystemTime() {
        Duration behind = Duration.between(clock.instant(), Instant.now());
        if (!behind.isNegative()) {
            clock.advance(behind);
        }
    }

    private String adminLogin() throws Exception {
        memberRepository.save(Member.createAdmin("flow-admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        return login("flow-admin@test.com");
    }

    private String signupAndLogin(String email, String nickname) throws Exception {
        perform(post("/api/auth/signup"), null, Map.of("email", email, "password", PASSWORD, "name", "홍길동",
                "nickname", nickname, "phone", "010-1234-5678"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.memberId").isNumber());
        return login(email);
    }

    private String login(String email) throws Exception {
        JsonNode token = data(perform(post("/api/auth/login"), null, Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.grantType").value("Bearer"))
                .andReturn());
        return "Bearer " + token.get("accessToken").asText();
    }

    /** 주문 생성(PENDING) → 결제 승인(PAID). 토스 결제창이 돌려주는 paymentKey는 "pk-" + 주문 번호로 흉내 낸다 */
    private JsonNode orderAndPay(String token, long groupBuyId, int quantity) throws Exception {
        JsonNode order = data(perform(post("/api/orders"), token, Map.of(
                "items", List.of(Map.of("groupBuyId", groupBuyId, "quantity", quantity)),
                "receiverName", "홍길동", "receiverPhone", "010-1234-5678", "address", "서울특별시 중구 세종대로 110"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn());
        String orderNumber = order.get("orderNumber").asText();
        perform(post("/api/payments/confirm"), token, Map.of("paymentKey", "pk-" + orderNumber,
                "orderId", orderNumber, "amount", order.get("totalPrice").asInt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("PAID"));
        return order;
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder, String token, Object body) throws Exception {
        if (token != null) {
            builder.header(HttpHeaders.AUTHORIZATION, token);
        }
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(builder);
    }

    private static long orderId(JsonNode order) {
        return order.get("orderId").asLong();
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    /** GET /api/orders/me 의 가장 최근 주문의 첫 주문 상품 */
    private JsonNode myFirstOrderItem(String token) throws Exception {
        JsonNode page = data(perform(get("/api/orders/me"), token, null).andExpect(status().isOk()).andReturn());
        return page.get("content").get(0).get("items").get(0);
    }

    private static TossPaymentResponse tossCanceled(String paymentKey) {
        OffsetDateTime now = OffsetDateTime.now();
        return new TossPaymentResponse(paymentKey, null, "구간 배송비 피규어", "PARTIAL_CANCELED", "카드", null, 0L, now, now);
    }

    private static TossPaymentResponse tossDone(String paymentKey, String orderId, long amount) {
        OffsetDateTime now = OffsetDateTime.now();
        return new TossPaymentResponse(paymentKey, orderId, "한정판 피규어", "DONE", "카드", amount, amount, now, now);
    }

    /** FK 순서대로 지운다 (다른 통합 테스트와 같은 H2 DB를 쓴다) */
    private void cleanUp() {
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from payment_log");
        jdbcTemplate.update("delete from payment");
        jdbcTemplate.update("delete from order_item");
        jdbcTemplate.update("delete from orders");
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from product_image");
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
