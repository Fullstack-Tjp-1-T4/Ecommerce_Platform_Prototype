package com.shop.domain.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.review.repository.ReviewRepository;
import com.shop.support.MutableClock;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** 리뷰 작성 시 구매 확정 주문 상품 확인 (REVIEW_003 · REVIEW_002) 통합 테스트 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class ReviewPurchaseIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final AtomicInteger ORDER_SEQ = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    GroupBuyRepository groupBuyRepository;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    ReviewRepository reviewRepository;

    @Autowired
    MutableClock clock;

    Member buyer;
    Member other;
    Product product;
    Product otherProduct;
    GroupBuy groupBuy;
    String buyerToken;
    String otherToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        buyer = memberRepository.save(Member.createUser("buyer@test.com", passwordEncoder.encode(PASSWORD),
                "구매자", "구매자닉", "010-1111-1111"));
        other = memberRepository.save(Member.createUser("other@test.com", passwordEncoder.encode(PASSWORD),
                "다른사람", "다른닉", "010-2222-2222"));
        buyerToken = login("buyer@test.com");
        otherToken = login("other@test.com");

        Category category = categoryRepository.save(Category.create("피규어"));
        product = productRepository.save(Product.create(category, "건담", "설명", null, ItemCondition.NEW));
        otherProduct = productRepository.save(Product.create(category, "자쿠", "설명", null, ItemCondition.NEW));
        LocalDateTime now = LocalDateTime.now(clock);
        groupBuy = groupBuyRepository.save(GroupBuy.create(product, "일본", 45000, 285000, 38000,
                ShippingFeeTiers.flat(142500),
                2, 30, 15, now.minusDays(10), now.plusDays(10)));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 본인의 구매 확정 주문 상품이면 201, 상품 평균 평점·리뷰 수 갱신")
    void createWhenConfirmed() throws Exception {
        Long orderItemId = createConfirmedOrderItem(buyer);

        createReview(buyerToken, orderItemId, product.getId(), 4)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data").isNumber());

        Product reloaded = productRepository.findById(product.getId()).orElseThrow();
        assertThat(reloaded.getReviewCount()).isEqualTo(1);
        assertThat(reloaded.getAvgRating()).isEqualByComparingTo(new BigDecimal("4.0"));
    }

    @Test
    @DisplayName("2. 결제만 하고 구매 확정 전(PAID)이면 400 REVIEW_003")
    void notConfirmedYet() throws Exception {
        Long orderItemId = createPaidOrderItem(buyer);

        expectReview003(createReview(buyerToken, orderItemId, product.getId(), 5), 0);
    }

    @Test
    @DisplayName("3. 다른 회원의 구매 확정 주문 상품이면 400 REVIEW_003")
    void otherMembersOrderItem() throws Exception {
        Long orderItemId = createConfirmedOrderItem(buyer);

        expectReview003(createReview(otherToken, orderItemId, product.getId(), 5), 0);
    }

    @Test
    @DisplayName("4. 주문 상품과 다른 상품 ID로 요청하면 400 REVIEW_003")
    void productMismatch() throws Exception {
        Long orderItemId = createConfirmedOrderItem(buyer);

        expectReview003(createReview(buyerToken, orderItemId, otherProduct.getId(), 5), 0);
    }

    @Test
    @DisplayName("5. 없는 주문 상품 ID면 400 REVIEW_003")
    void orderItemNotFound() throws Exception {
        expectReview003(createReview(buyerToken, 999_999L, product.getId(), 5), 0);
    }

    @Test
    @DisplayName("6. 같은 주문 상품으로 두 번 쓰면 두 번째는 409 REVIEW_002")
    void duplicate() throws Exception {
        Long orderItemId = createConfirmedOrderItem(buyer);
        createReview(buyerToken, orderItemId, product.getId(), 5).andExpect(status().isCreated());

        createReview(buyerToken, orderItemId, product.getId(), 3)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REVIEW_002"));
        assertThat(reviewRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("7. 남의 주문 상품에 이미 리뷰가 있어도 REVIEW_002가 아니라 400 REVIEW_003 (중복 여부 노출 안 함)")
    void otherMemberCannotProbeDuplicate() throws Exception {
        Long orderItemId = createConfirmedOrderItem(buyer);
        createReview(buyerToken, orderItemId, product.getId(), 5).andExpect(status().isCreated());

        expectReview003(createReview(otherToken, orderItemId, product.getId(), 1), 1);
    }

    /** 400 REVIEW_003이고, 리뷰가 새로 저장되지 않았는지 (expectedReviewCount = 요청 전 리뷰 수) */
    private void expectReview003(ResultActions result, long expectedReviewCount) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REVIEW_003"))
                .andExpect(jsonPath("$.message").value("구매 확정된 주문만 리뷰를 작성할 수 있습니다."));
        assertThat(reviewRepository.count()).isEqualTo(expectedReviewCount);
    }

    /**
     * 결제 완료(PAID) 주문 상품. 토스 결제를 거치지 않고 백엔드C 엔티티의 공개 메서드로 상태를 만든다.
     * (주문 엔티티 메서드 이름이 바뀌면 여기도 같이 고친다)
     */
    private Long createPaidOrderItem(Member member) {
        return transactionTemplate.execute(status -> {
            Member owner = memberRepository.findById(member.getId()).orElseThrow();
            GroupBuy target = groupBuyRepository.findById(groupBuy.getId()).orElseThrow();
            Order order = Order.create(owner, "REVIEW-TEST-" + ORDER_SEQ.incrementAndGet(), "받는분", "010-0000-0000", "서울");
            order.addItem(target, 1);
            order.markPaid();
            orderRepository.save(order);
            orderRepository.flush();
            return order.getOrderItems().get(0).getId();
        });
    }

    /** 구매 확정(CONFIRMED) 주문 상품: 결제 완료 → 공동구매 목표 달성·배송 완료 → 구매 확정 */
    private Long createConfirmedOrderItem(Member member) {
        Long orderItemId = createPaidOrderItem(member);
        jdbcTemplate.update("update group_buy set status = 'SUCCESS', shipping_status = 'DELIVERED', delivered_at = ?"
                + " where group_buy_id = ?", Timestamp.valueOf(LocalDateTime.now(clock)), groupBuy.getId());
        transactionTemplate.executeWithoutResult(status -> {
            Long orderId = jdbcTemplate.queryForObject(
                    "select order_id from order_item where order_item_id = ?", Long.class, orderItemId);
            orderRepository.findById(orderId).orElseThrow().confirmPurchase(LocalDateTime.now(clock));
        });
        return orderItemId;
    }

    private ResultActions createReview(String token, Long orderItemId, Long productId, int rating) throws Exception {
        return mockMvc.perform(post("/api/reviews")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "orderItemId", orderItemId, "productId", productId,
                        "rating", rating, "content", "좋아요"))));
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    /** 리뷰를 먼저 지워 다른 테스트(주문 테스트의 order_item 삭제 등)를 막지 않게 하고, FK 순서대로 지운다 */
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
