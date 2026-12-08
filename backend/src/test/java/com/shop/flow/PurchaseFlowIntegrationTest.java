package com.shop.flow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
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
 * (주문·결제·배송은 아직 시스템 시각 LocalDateTime.now()를 써서, 시각뿐 아니라 시간대도 다를 수 있다.
 *  공통 시계는 Asia/Seoul, CI 서버는 UTC → 모집 기간을 두 현지 시각을 모두 포함하게 잡는다)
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

        // 모집 기간은 공통 시계의 현지 시각(Asia/Seoul)과 시스템 현지 시각(CI는 UTC) 둘 다 포함하게 잡는다.
        // 주문·결제는 LocalDateTime.now()(시스템 시간대)로 기간을 검사해서, 시간대가 다르면 9시간 어긋난다.
        LocalDateTime clockNow = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime systemNow = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime startAt = (clockNow.isBefore(systemNow) ? clockNow : systemNow).minusHours(1);
        LocalDateTime endAt = (clockNow.isAfter(systemNow) ? clockNow : systemNow).plusDays(1);
        MvcResult created = perform(post("/api/admin/group-buys"), adminToken, Map.of(
                "productId", product.getId(), "originCountry", "일본", "itemPrice", ITEM_PRICE,
                "totalShippingFee", TOTAL_SHIPPING_FEE, "soloShippingFee", 15_000,
                "targetCount", TARGET_COUNT, "maxCount", 10,
                "startAt", startAt.toString(), "endAt", endAt.toString()))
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
        clock.advance(Duration.between(LocalDateTime.now(clock), endAt).plusMinutes(1));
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

    // ===== 도우미 =====

    /**
     * 공통 시계가 실제 현재 시각보다 뒤처져 있으면 현재 시각까지 앞으로 보낸다.
     * (공동구매 등록·장바구니는 공통 시계, 주문·결제는 시스템 시각을 써서 둘을 맞춰야 기간 검사가 어긋나지 않는다)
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
