package com.shop.domain.groupbuy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.dto.GroupBuyCreateRequest;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.service.GroupBuyService;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.global.exception.CustomException;
import com.shop.support.MutableClock;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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

/** 공동구매 등록 시 같은 상품의 OPEN 공동구매 중복 금지 (409 GROUP_BUY_005) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class GroupBuyDuplicateIntegrationTest {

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
    GroupBuyService groupBuyService;

    @Autowired
    MutableClock clock;

    Category category;
    Product product;
    String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        adminToken = login("admin@test.com");
        category = categoryRepository.save(Category.create("리빙"));
        product = productRepository.save(Product.create(category, "핸드드립 커피 세트", "설명", null, ItemCondition.NEW));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 같은 상품에 OPEN 공동구매가 있으면 409 GROUP_BUY_005, 새로 저장 안 됨")
    void openExists() throws Exception {
        createGroupBuy(product).andExpect(status().isCreated());

        createGroupBuy(product)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("GROUP_BUY_005"))
                .andExpect(jsonPath("$.message").value("이미 모집 중인 공동구매가 있습니다."));
        assertThat(groupBuyRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("2. 마감 시각이 지났어도 스케줄러가 아직 닫지 않아 status가 OPEN이면 409")
    void expiredButStillOpen() throws Exception {
        LocalDateTime now = LocalDateTime.now(clock);
        groupBuyRepository.save(GroupBuy.create(product, "일본", 54000, 150000, 28000,
                ShippingFeeTiers.flat(10000), 15, 40, 2,
                now.minusDays(10), now.minusHours(1)));

        createGroupBuy(product)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_005"));
    }

    @Test
    @DisplayName("3. 이전 공동구매가 SUCCESS로 끝났으면 다시 등록하면 201")
    void reopenAfterSuccess() throws Exception {
        reopenAfter(GroupBuyStatus.SUCCESS);
    }

    @Test
    @DisplayName("4. 이전 공동구매가 FAILED로 끝났으면 다시 등록하면 201")
    void reopenAfterFailed() throws Exception {
        reopenAfter(GroupBuyStatus.FAILED);
    }

    @Test
    @DisplayName("5. 다른 상품의 OPEN 공동구매는 영향 없음 → 201")
    void otherProductUnaffected() throws Exception {
        createGroupBuy(product).andExpect(status().isCreated());
        Product other = productRepository.save(Product.create(category, "스테인리스 텀블러", null, null, ItemCondition.NEW));

        createGroupBuy(other).andExpect(status().isCreated());
        assertThat(groupBuyRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("6. 같은 상품으로 동시에 5번 등록해도 1건만 생기고 나머지는 GROUP_BUY_005 (상품 행 잠금)")
    void concurrentCreate() throws Exception {
        int threads = 5;
        LocalDateTime now = LocalDateTime.now(clock);
        GroupBuyCreateRequest request = new GroupBuyCreateRequest(product.getId(), "일본", 54000, 150000, 28000,
                10000, 10000, 10000, 15, 40, 2, now, now.plusDays(7));
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Object>> results = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        return groupBuyService.createGroupBuy(request);
                    } catch (CustomException e) {
                        return e.getErrorCode();
                    }
                }));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            int created = 0;
            int conflicts = 0;
            for (Future<Object> result : results) {
                Object value = result.get(20, TimeUnit.SECONDS);
                if (value instanceof Long) {
                    created++;
                } else if (value == GroupBuyErrorCode.ALREADY_OPEN) {
                    conflicts++;
                }
            }
            assertThat(created).isEqualTo(1);
            assertThat(conflicts).isEqualTo(threads - 1);
            assertThat(groupBuyRepository.count()).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    private void reopenAfter(GroupBuyStatus finished) throws Exception {
        long firstId = data(createGroupBuy(product).andExpect(status().isCreated()));
        // 마감 처리(스케줄러·GroupBuy.close())를 거친 것처럼 상태만 바꾼다
        jdbcTemplate.update("update group_buy set status = ? where group_buy_id = ?", finished.name(), firstId);

        long secondId = data(createGroupBuy(product).andExpect(status().isCreated()));

        assertThat(secondId).isNotEqualTo(firstId);
        assertThat(groupBuyRepository.findById(secondId).orElseThrow().getStatus()).isEqualTo(GroupBuyStatus.OPEN);
        // 다시 연 뒤에는 또 OPEN이 있으므로 막힌다
        createGroupBuy(product).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_005"));
    }

    private ResultActions createGroupBuy(Product target) throws Exception {
        LocalDateTime now = LocalDateTime.now(clock);
        Map<String, Object> body = new HashMap<>();
        body.put("productId", target.getId());
        body.put("originCountry", "일본");
        body.put("itemPrice", 54000);
        body.put("totalShippingFee", 150000);
        body.put("soloShippingFee", 28000);
        body.put("shippingFeeTier1", 10000);
        body.put("shippingFeeTier2", 10000);
        body.put("shippingFeeTier3", 10000);
        body.put("targetCount", 15);
        body.put("maxCount", 40);
        body.put("maxPerMember", 2);
        body.put("startAt", now.withNano(0).toString());
        body.put("endAt", now.plusDays(7).withNano(0).toString());
        return mockMvc.perform(post("/api/admin/group-buys")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private long data(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).get("data").asLong();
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
        jdbcTemplate.update("delete from product_image");
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
