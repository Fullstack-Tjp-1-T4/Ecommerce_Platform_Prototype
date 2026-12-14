package com.shop.domain.groupbuy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.support.MutableClock;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 공동구매 에러 코드 GROUP_BUY_001~004 통합 테스트 (통합 설계서 8장) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class GroupBuyErrorCodeIntegrationTest {

    private static final String PASSWORD = "password123";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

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
    MutableClock clock;

    Product product;
    String adminToken;
    String userToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        memberRepository.save(Member.createUser("user@test.com", passwordEncoder.encode(PASSWORD),
                "홍길동", "구매자", "010-1234-5678"));
        adminToken = login("admin@test.com");
        userToken = login("user@test.com");

        Category category = categoryRepository.save(Category.create("피규어"));
        product = productRepository.save(Product.create(category, "건담", "설명", null, ItemCondition.NEW));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 없는 공동구매 조회는 404 GROUP_BUY_001")
    void notFound() throws Exception {
        mockMvc.perform(get("/api/group-buys/{id}", 999_999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("GROUP_BUY_001"));
    }

    @Test
    @DisplayName("2. 종료 일시가 시작 일시보다 빠르면 400 GROUP_BUY_002")
    void invalidPeriod() throws Exception {
        LocalDateTime start = LocalDateTime.now(clock).plusDays(5);
        createGroupBuy(10, 30, start, start.minusDays(1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_002"));
    }

    @Test
    @DisplayName("3. 목표 인원이 한정 수량보다 크면 400 GROUP_BUY_003, 같으면 201")
    void targetCountGreaterThanMaxCount() throws Exception {
        LocalDateTime start = LocalDateTime.now(clock);
        createGroupBuy(30, 10, start, start.plusDays(7))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_003"));

        createGroupBuy(10, 10, start, start.plusDays(7))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("4. 마감된 공동구매를 장바구니에 담으면 400 GROUP_BUY_004")
    void notPurchasable() throws Exception {
        GroupBuy closed = groupBuyRepository.save(GroupBuy.create(product, "일본", 10000, 50000, 20000,
                ShippingFeeTiers.flat(5000),
                10, 30, 3, LocalDateTime.now(clock).minusDays(10), LocalDateTime.now(clock).minusDays(1)));

        mockMvc.perform(post("/api/cart-items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("groupBuyId", closed.getId(), "quantity", 1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_004"));
    }

    @Test
    @DisplayName("5. 시계 기준으로 이미 지난 종료 일시면 400 GROUP_BUY_002")
    void endAtAlreadyPassed() throws Exception {
        LocalDateTime now = LocalDateTime.now(clock);
        createGroupBuy(10, 30, now.minusDays(3), now.minusMinutes(1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_002"));
    }

    @Test
    @DisplayName("6. 장바구니 담기: 시작 전 GROUP_BUY_004 → 시작 후 201 → 마감 후 GROUP_BUY_004")
    void purchasableOnlyDuringPeriod() throws Exception {
        LocalDateTime now = LocalDateTime.now(clock);
        GroupBuy groupBuy = groupBuyRepository.save(GroupBuy.create(product, "일본", 10000, 50000, 20000,
                ShippingFeeTiers.flat(5000),
                10, 30, 3, now.plusHours(1), now.plusHours(3)));

        addToCart(groupBuy)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_004"));

        clock.advance(Duration.ofHours(2));
        addToCart(groupBuy).andExpect(status().isCreated());

        clock.advance(Duration.ofHours(2));
        addToCart(groupBuy)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_004"));
    }

    private ResultActions addToCart(GroupBuy groupBuy) throws Exception {
        return mockMvc.perform(post("/api/cart-items")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("groupBuyId", groupBuy.getId(), "quantity", 1))));
    }

    private ResultActions createGroupBuy(int targetCount, int maxCount, LocalDateTime startAt, LocalDateTime endAt)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("productId", product.getId());
        body.put("originCountry", "일본");
        body.put("itemPrice", 45000);
        body.put("totalShippingFee", 285000);
        body.put("soloShippingFee", 38000);
        body.put("shippingFeeTier1", 28500);
        body.put("shippingFeeTier2", 28500);
        body.put("shippingFeeTier3", 28500);
        body.put("targetCount", targetCount);
        body.put("maxCount", maxCount);
        body.put("maxPerMember", Math.max(1, GroupBuy.maxAllowedPerMember(maxCount, targetCount)));
        body.put("startAt", startAt.withNano(0).toString());
        body.put("endAt", endAt.withNano(0).toString());
        return mockMvc.perform(post("/api/admin/group-buys")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    /** 다른 테스트에 영향이 없도록 이 테스트가 만든 데이터를 FK 순서대로 지운다 */
    private void cleanUp() {
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from product_image");
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
