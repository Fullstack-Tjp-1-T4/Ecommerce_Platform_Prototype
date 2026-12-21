package com.shop.domain.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.cart.repository.CartItemRepository;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.member.service.DevUserInitializer;
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.payment.repository.PaymentRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.product.service.DevCatalogInitializer;
import com.shop.domain.product.service.ProductImageService;
import com.shop.domain.review.service.DevOrderReviewInitializer;
import com.shop.domain.review.service.ReviewService;
import com.shop.global.file.FileStorageService;
import com.shop.support.MutableClock;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/** dev 시연 주문·리뷰 데이터 (DevOrderReviewInitializer). test 프로필에서는 빈이 없으므로 직접 만들어 실행한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
@TestPropertySource(properties = "app.file.upload-dir=build/test-uploads")
class DevOrderReviewInitializerTest {

    private static final String PASSWORD = "password123";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired EntityManager entityManager;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired MutableClock clock;
    @Autowired CategoryRepository categoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired GroupBuyRepository groupBuyRepository;
    @Autowired CartItemRepository cartItemRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired OrderItemRepository orderItemRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired ReviewService reviewService;
    @Autowired ProductImageService productImageService;
    @Autowired FileStorageService fileStorageService;

    DevCatalogInitializer catalogInitializer;
    DevOrderReviewInitializer orderReviewInitializer;

    @BeforeEach
    void setUp() {
        cleanUp();
        catalogInitializer = new DevCatalogInitializer(categoryRepository, productRepository, groupBuyRepository,
                cartItemRepository, memberRepository, productImageService, jdbcTemplate, entityManager, clock);
        orderReviewInitializer = new DevOrderReviewInitializer(orderRepository, paymentRepository, memberRepository,
                groupBuyRepository, reviewService, jdbcTemplate, clock);
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 주문 5건: 회원·공동구매·주문 상태·금액·결제 상태, 주문 시각은 공동구매 기간 안")
    void orders() {
        saveUsers();
        seedAll();

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                select m.email, p.name, o.status as order_status, i.status as item_status, o.total_price,
                       pay.status as pay_status, pay.amount, pay.payment_key, o.created_at, g.start_at, g.end_at
                from orders o
                join member m on m.member_id = o.member_id
                join order_item i on i.order_id = o.order_id
                join group_buy g on g.group_buy_id = i.group_buy_id
                join product p on p.product_id = g.product_id
                join payment pay on pay.order_id = o.order_id
                order by o.order_number""");

        assertThat(rows).extracting(r -> r.get("email") + "|" + r.get("name") + "|" + r.get("order_status") + "|"
                + r.get("item_status") + "|" + r.get("total_price") + "|" + r.get("pay_status") + "|" + r.get("amount"))
                .containsExactlyInAnyOrder(
                        "user1@test.com|시카 진정 크림|PAID|ORDERED|34700|DONE|34700",
                        "user1@test.com|무쇠 주물 냄비|CONFIRMED|ORDERED|149000|DONE|149000",
                        "user2@test.com|무쇠 주물 냄비|PAID|ORDERED|149000|DONE|149000",
                        "user3@test.com|무쇠 주물 냄비|CONFIRMED|ORDERED|149000|DONE|149000",
                        "user3@test.com|구형 블루투스 스피커|CANCELED|CANCELED|50300|CANCELED|50300");
        for (Map<String, Object> row : rows) {
            assertThat((String) row.get("payment_key")).startsWith("DEV-SEED-ORD");
            LocalDateTime createdAt = ((Timestamp) row.get("created_at")).toLocalDateTime();
            assertThat(createdAt).isAfter(((Timestamp) row.get("start_at")).toLocalDateTime())
                    .isBefore(((Timestamp) row.get("end_at")).toLocalDateTime());
        }
    }

    @Test
    @DisplayName("2. 공동구매 참여 인원·판매 수량은 카탈로그 시드 숫자 그대로 (A안)")
    void groupBuyCountsUnchanged() {
        saveUsers();
        transactionTemplate.executeWithoutResult(status -> catalogInitializer.seed());
        List<Map<String, Object>> before = counts();

        transactionTemplate.executeWithoutResult(status -> orderReviewInitializer.seed());

        assertThat(counts()).isEqualTo(before);
    }

    @Test
    @DisplayName("3. 냄비 상품 상세: 리뷰 2건(5점·4점) → 평균 4.5, 분포 5점·4점 50%씩, 리뷰 목록 2건")
    void reviews() throws Exception {
        saveUsers();
        seedAll();
        Long potId = groupBuy(DevCatalogInitializer.DELIVERED_PRODUCT_NAME).getProduct().getId();

        mockMvc.perform(get("/api/products/{id}", potId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avgRating").value(4.5))
                .andExpect(jsonPath("$.data.reviewCount").value(2))
                .andExpect(jsonPath("$.data.ratingDistribution[0].rating").value(5))
                .andExpect(jsonPath("$.data.ratingDistribution[0].count").value(1))
                .andExpect(jsonPath("$.data.ratingDistribution[0].percent").value(50))
                .andExpect(jsonPath("$.data.ratingDistribution[1].rating").value(4))
                .andExpect(jsonPath("$.data.ratingDistribution[1].count").value(1))
                .andExpect(jsonPath("$.data.ratingDistribution[1].percent").value(50))
                .andExpect(jsonPath("$.data.ratingDistribution[2].count").value(0));
        mockMvc.perform(get("/api/products/{id}/reviews", potId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));
    }

    @Test
    @DisplayName("4. user2 냄비 주문은 구매 확정 버튼(API)으로 바로 확정되고, user3 환불 주문은 자동 환불 대상이 아니다")
    void demoActions() throws Exception {
        saveUsers();
        seedAll();
        Long user2OrderId = jdbcTemplate.queryForObject(
                "select o.order_id from orders o join member m on m.member_id = o.member_id"
                        + " where m.email = 'user2@test.com'", Long.class);

        mockMvc.perform(post("/api/orders/{id}/confirm", user2OrderId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login("user2@test.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"));
        assertThat(orderItemRepository.findRefundTargetIds()).isEmpty();
    }

    @Test
    @DisplayName("5. user1~3 중 하나라도 없거나, 시연 주문이 이미 있으면 건너뛴다")
    void skip() {
        memberRepository.save(Member.createUser("user1@test.com", "encoded", "테스트회원", "테스트회원1", null));
        memberRepository.save(Member.createUser("user2@test.com", "encoded", "테스트회원", "테스트회원2", null));
        seedAll();
        assertThat(orderRepository.count()).isZero();
        assertThat(count("review")).isZero();

        memberRepository.save(Member.createUser("user3@test.com", "encoded", "테스트회원", "테스트회원3", null));
        transactionTemplate.executeWithoutResult(status -> orderReviewInitializer.seed());
        transactionTemplate.executeWithoutResult(status -> orderReviewInitializer.seed());
        assertThat(orderRepository.count()).isEqualTo(5);
        assertThat(count("review")).isEqualTo(2);
    }

    @Test
    @DisplayName("5-1. 다른 상품·카테고리·주문이 이미 있는 DB: 카탈로그 → 주문·리뷰가 이어서 생기고, 두 번 실행해도 중복 없음")
    void seedsAlongsideOtherData() {
        saveUsers();
        Member user1 = memberRepository.findByEmail("user1@test.com").orElseThrow();
        Category existing = categoryRepository.save(Category.create("피규어"));
        Product other = productRepository.save(Product.create(existing, "[테스트] Gundam RX-78 한정판", "테스트 상품", null,
                ItemCondition.NEW));
        LocalDateTime now = LocalDateTime.now(clock);
        GroupBuy otherGroupBuy = groupBuyRepository.save(GroupBuy.create(other, "일본", 45000, 50000, 20000,
                ShippingFeeTiers.flat(5000), 10, 30, 3, now.minusDays(1), now.plusDays(7)));
        // 시연이 아닌 주문 (주문 엔티티 Order는 위의 @Order 애너테이션과 이름이 같아 전체 이름으로 쓴다)
        com.shop.domain.order.entity.Order otherOrder = com.shop.domain.order.entity.Order.create(user1,
                "ORD20261201000000-0001", "테스트회원", "010-0000-0000", "서울");
        otherOrder.addItem(otherGroupBuy, 1);
        orderRepository.saveAndFlush(otherOrder);

        seedAll();
        seedAll();

        assertThat(count("product")).isEqualTo(12);
        assertThat(count("group_buy")).isEqualTo(11);
        assertThat(orderRepository.count()).as("기존 1 + 시연 5").isEqualTo(6);
        assertThat(jdbcTemplate.queryForObject("select count(*) from orders where order_number like 'ORD%-DEMO%'",
                Long.class)).isEqualTo(5);
        assertThat(count("payment")).isEqualTo(5);
        assertThat(count("review")).isEqualTo(2);
        assertThat(count("cart_item")).isEqualTo(2);
        assertThat(orderRepository.findById(otherOrder.getId())).isPresent();
    }

    @Test
    @DisplayName("6. 카탈로그 시드(@Order 1) 다음에 실행(@Order 2), 프로필은 시연 회원과 같은 조건")
    void orderAndProfile() throws Exception {
        var catalog = DevCatalogInitializer.class.getMethod("onApplicationReady");
        var orderReview = DevOrderReviewInitializer.class.getMethod("onApplicationReady");
        assertThat(catalog.getAnnotation(EventListener.class).value()).containsExactly(ApplicationReadyEvent.class);
        assertThat(orderReview.getAnnotation(EventListener.class).value()).containsExactly(ApplicationReadyEvent.class);
        assertThat(catalog.getAnnotation(Order.class).value()).isLessThan(orderReview.getAnnotation(Order.class).value());
        assertThat(DevOrderReviewInitializer.class.getAnnotation(Profile.class).value())
                .containsExactly(DevUserInitializer.class.getAnnotation(Profile.class).value());
    }

    private void seedAll() {
        transactionTemplate.executeWithoutResult(status -> catalogInitializer.seed());
        transactionTemplate.executeWithoutResult(status -> orderReviewInitializer.seed());
    }

    private void saveUsers() {
        for (int i = 1; i <= 3; i++) {
            memberRepository.save(Member.createUser("user" + i + "@test.com", passwordEncoder.encode(PASSWORD),
                    "테스트회원", "테스트회원" + i, null));
        }
    }

    private GroupBuy groupBuy(String productName) {
        return groupBuyRepository.findFirstByProductNameOrderByIdDesc(productName).orElseThrow();
    }

    private List<Map<String, Object>> counts() {
        return jdbcTemplate.queryForList(
                "select group_buy_id, participant_count, current_count from group_buy order by group_buy_id");
    }

    private long count(String table) {
        return jdbcTemplate.queryForObject("select count(*) from " + table, Long.class);
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    private void cleanUp() {
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from payment_log");
        jdbcTemplate.update("delete from payment");
        jdbcTemplate.update("delete from order_item");
        jdbcTemplate.update("delete from orders");
        jdbcTemplate.update("delete from cart_item");
        // 시드가 업로드 폴더(build/test-uploads)에 복사한 예시 이미지도 지운다
        jdbcTemplate.queryForList("select image_url from product_image", String.class)
                .forEach(fileStorageService::delete);
        jdbcTemplate.update("delete from product_image");
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
