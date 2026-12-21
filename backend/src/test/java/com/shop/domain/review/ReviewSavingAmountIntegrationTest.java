package com.shop.domain.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderItem;
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.review.dto.MyReviewResponse;
import com.shop.domain.review.dto.ReviewResponse;
import com.shop.domain.review.entity.Review;
import com.shop.domain.review.repository.ReviewRepository;
import com.shop.domain.review.service.ReviewService;
import com.shop.global.response.PageResponse;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 리뷰 응답의 배송비 절감 인증 savingAmount (상품 리뷰 목록 · 내 리뷰 목록 · 리뷰 수정 응답).
 * 계산 규칙은 OrderItem.getSavingAmount() (OrderItemSavingAmountTest). 여기서는 리뷰 응답에 실제 주문 상품 값이 붙는지와 N+1을 본다.
 * 혼자 배송비 38,000 / 구간 12,000 · 12,000 · 9,000, 목표 10명, 1인 배송비 12,000으로 주문.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReviewSavingAmountIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final AtomicInteger ORDER_SEQ = new AtomicInteger();
    private static final int SOLO = 38_000;
    private static final ShippingFeeTiers TIERS = new ShippingFeeTiers(12_000, 12_000, 9_000);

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
    OrderItemRepository orderItemRepository;

    @Autowired
    ReviewRepository reviewRepository;

    @Autowired
    ReviewService reviewService;

    @Autowired
    EntityManagerFactory entityManagerFactory;

    Member me;
    String myToken;
    Category category;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        me = memberRepository.save(Member.createUser("me@test.com", passwordEncoder.encode(PASSWORD),
                "나", "내닉네임", "010-1111-1111"));
        myToken = login("me@test.com");
        category = categoryRepository.save(Category.create("피규어"));
    }

    @AfterEach
    void tearDown() {
        statistics().setStatisticsEnabled(false);
        cleanUp();
    }

    @Test
    @DisplayName("1. 확정 배송비(9,000)가 낸 배송비(12,000)보다 낮으면 차액 환불 전에도 38,000 - 9,000 = 29,000")
    void finalFeeBeforeRefund() throws Exception {
        GroupBuy groupBuy = groupBuy("건담");
        Long orderItemId = confirmedOrderItem(groupBuy, 1, 25);
        review(groupBuy.getProduct(), orderItemId);

        productReviews(groupBuy.getProduct())
                .andExpect(jsonPath("$.data.content[0].savingAmount").value(29_000));
    }

    @Test
    @DisplayName("2. 차액 환불(3,000) 후에도 같은 값 29,000")
    void sameAfterRefund() throws Exception {
        GroupBuy groupBuy = groupBuy("건담");
        Long orderItemId = confirmedOrderItem(groupBuy, 1, 25);
        transactionTemplate.executeWithoutResult(s -> {
            OrderItem item = orderItemRepository.findById(orderItemId).orElseThrow();
            item.getOrder().refundItemShipping(item, item.getShippingOverpaid());
        });
        assertThat(orderItemRepository.findById(orderItemId).orElseThrow().getShippingRefundAmount()).isEqualTo(3_000);
        review(groupBuy.getProduct(), orderItemId);

        productReviews(groupBuy.getProduct())
                .andExpect(jsonPath("$.data.content[0].savingAmount").value(29_000));
    }

    @Test
    @DisplayName("3. 확정 배송비가 낸 배송비와 같으면(10~19명 → 12,000) 38,000 - 12,000 = 26,000")
    void finalFeeSameAsPaid() throws Exception {
        GroupBuy groupBuy = groupBuy("건담");
        review(groupBuy.getProduct(), confirmedOrderItem(groupBuy, 1, 12));

        productReviews(groupBuy.getProduct())
                .andExpect(jsonPath("$.data.content[0].savingAmount").value(26_000));
    }

    @Test
    @DisplayName("4. 수량 3개여도 배송비 1인 1회 기준이라 29,000")
    void quantityDoesNotMultiply() throws Exception {
        GroupBuy groupBuy = groupBuy("건담");
        review(groupBuy.getProduct(), confirmedOrderItem(groupBuy, 3, 25));

        productReviews(groupBuy.getProduct())
                .andExpect(jsonPath("$.data.content[0].savingAmount").value(29_000));
    }

    @Test
    @DisplayName("5. 낸 배송비가 혼자 배송비보다 크면 0 (음수 아님)")
    void neverNegative() throws Exception {
        GroupBuy groupBuy = groupBuy("건담", 10_000);
        review(groupBuy.getProduct(), confirmedOrderItem(groupBuy, 1, 12));

        productReviews(groupBuy.getProduct())
                .andExpect(jsonPath("$.data.content[0].savingAmount").value(0));
    }

    @Test
    @DisplayName("6. 주문 상품을 찾을 수 없는 리뷰는 null이고 목록은 정상 (실제 주문 상품이 있는 리뷰는 값이 나옴)")
    void missingOrderItemIsNull() throws Exception {
        GroupBuy groupBuy = groupBuy("건담");
        Review withOrder = review(groupBuy.getProduct(), confirmedOrderItem(groupBuy, 1, 25));
        Review orphan = review(groupBuy.getProduct(), 987_654L);

        productReviews(groupBuy.getProduct())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.content[0].reviewId").value(orphan.getId()))
                .andExpect(jsonPath("$.data.content[0].savingAmount").value(nullValue()))
                .andExpect(jsonPath("$.data.content[1].reviewId").value(withOrder.getId()))
                .andExpect(jsonPath("$.data.content[1].savingAmount").value(29_000));
    }

    @Test
    @DisplayName("7. 상품 리뷰 목록(비회원 공개)에 savingAmount 필드가 나온다")
    void productReviewListHasField() throws Exception {
        GroupBuy groupBuy = groupBuy("건담");
        review(groupBuy.getProduct(), confirmedOrderItem(groupBuy, 1, 25));

        mockMvc.perform(get("/api/products/" + groupBuy.getProduct().getId() + "/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].nickname").value("내닉네임"))
                .andExpect(jsonPath("$.data.content[0].savingAmount").value(29_000));
    }

    @Test
    @DisplayName("8. 내 리뷰 목록 GET /api/reviews/me 에 savingAmount가 나온다")
    void myReviewsHaveField() throws Exception {
        GroupBuy groupBuy = groupBuy("건담");
        review(groupBuy.getProduct(), confirmedOrderItem(groupBuy, 1, 25));

        mockMvc.perform(get("/api/reviews/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].savingAmount").value(29_000));
    }

    @Test
    @DisplayName("9. 리뷰 수정 응답(PATCH)에도 savingAmount가 나온다")
    void updateResponseHasField() throws Exception {
        GroupBuy groupBuy = groupBuy("건담");
        Review review = review(groupBuy.getProduct(), confirmedOrderItem(groupBuy, 1, 25));

        mockMvc.perform(patch("/api/reviews/" + review.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 4, "content", "고친 내용"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value("고친 내용"))
                .andExpect(jsonPath("$.data.savingAmount").value(29_000));
    }

    @Test
    @DisplayName("10. N+1 없음: 서로 다른 주문 상품의 리뷰 3개를 2개씩 조회해도 주문 상품 조회는 1번 (상품 리뷰 목록 · 내 리뷰 목록)")
    void noNPlusOne() {
        Product product = groupBuy("건담").getProduct();
        for (int i = 1; i <= 3; i++) {
            GroupBuy groupBuy = groupBuy("상품" + i);
            review(product, confirmedOrderItem(groupBuy, 1, 25));
        }
        Statistics statistics = statistics();
        statistics.setStatisticsEnabled(true);
        PageRequest firstTwo = PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "id"));

        statistics.clear();
        PageResponse<ReviewResponse> productPage = reviewService.getReviews(product.getId(), firstTwo);
        assertThat(productPage.content()).extracting(ReviewResponse::savingAmount).containsExactly(29_000, 29_000);
        assertThat(statistics.getEntityFetchCount()).as("상품 리뷰 목록: LAZY 따로 불러온 횟수").isZero();
        // 상품 확인 1 + 리뷰 목록 1 + 개수 1 + 주문 상품 1 + 리뷰 사진 1
        assertThat(statistics.getPrepareStatementCount()).as("상품 리뷰 목록 SQL 수").isEqualTo(5);

        statistics.clear();
        PageResponse<MyReviewResponse> myPage = reviewService.getMyReviews(me.getId(), 0, 2);
        assertThat(myPage.content()).extracting(MyReviewResponse::savingAmount).containsExactly(29_000, 29_000);
        assertThat(statistics.getEntityFetchCount()).as("내 리뷰 목록: LAZY 따로 불러온 횟수").isZero();
        // 리뷰 목록 1 + 개수 1 + 주문 상품 1 + 리뷰 사진 1
        assertThat(statistics.getPrepareStatementCount()).as("내 리뷰 목록 SQL 수").isEqualTo(4);
    }

    private ResultActions productReviews(Product product) throws Exception {
        return mockMvc.perform(get("/api/products/" + product.getId() + "/reviews")).andExpect(status().isOk());
    }

    private GroupBuy groupBuy(String productName) {
        return groupBuy(productName, SOLO);
    }

    /** 상품 1개와 모집 중 공동구매 (가격 45,000, 목표 10명, 한정 90개) */
    private GroupBuy groupBuy(String productName, int solo) {
        Product product = productRepository.save(Product.create(category, productName, "설명", null, ItemCondition.NEW));
        LocalDateTime now = LocalDateTime.now();
        return groupBuyRepository.save(GroupBuy.create(product, "일본", 45_000, 180_000, solo, TIERS,
                10, 90, 9, now.minusDays(10), now.plusDays(10)));
    }

    /**
     * 구매 확정된 주문 상품 (1인 배송비 12,000으로 결제 → 최종 finalParticipants명으로 목표 달성 마감 → 배송 완료 → 구매 확정).
     * 확정 배송비는 GroupBuy.close()가 최종 인원 구간으로 정한다. 반환값은 orderItemId
     */
    private Long confirmedOrderItem(GroupBuy groupBuy, int quantity, int finalParticipants) {
        return transactionTemplate.execute(s -> {
            Member owner = memberRepository.findById(me.getId()).orElseThrow();
            GroupBuy target = groupBuyRepository.findById(groupBuy.getId()).orElseThrow();
            Order order = Order.create(owner, "REVIEW-SAVING-TEST-" + ORDER_SEQ.incrementAndGet(),
                    "받는분", "010-0000-0000", "서울");
            order.addItem(target, quantity, 12_000);
            order.markPaid();
            orderRepository.save(order);
            ReflectionTestUtils.setField(target, "participantCount", finalParticipants);
            target.close();
            target.changeShippingStatus(ShippingStatus.READY, LocalDateTime.now());
            target.changeShippingStatus(ShippingStatus.SHIPPING, LocalDateTime.now());
            target.changeShippingStatus(ShippingStatus.DELIVERED, LocalDateTime.now());
            order.confirmPurchase(LocalDateTime.now());
            orderRepository.flush();
            return order.getOrderItems().get(0).getId();
        });
    }

    private Review review(Product product, Long orderItemId) {
        return reviewRepository.save(Review.create(memberRepository.findById(me.getId()).orElseThrow(),
                product, orderItemId, 5, "좋아요"));
    }

    private Statistics statistics() {
        return entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    /** FK 순서대로 지운다 (다른 통합 테스트가 남긴 데이터도 함께) */
    private void cleanUp() {
        jdbcTemplate.update("delete from review_image");
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from payment_log");
        jdbcTemplate.update("delete from payment");
        jdbcTemplate.update("delete from order_item");
        jdbcTemplate.update("delete from orders");
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from product_image");
        jdbcTemplate.update("delete from group_buy");
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
