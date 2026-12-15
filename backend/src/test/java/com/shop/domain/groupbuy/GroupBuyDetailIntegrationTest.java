package com.shop.domain.groupbuy;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.support.MutableClock;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 공동구매 상세 조회 (GET /api/group-buys/{id})의 배송 정보 통합 테스트 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class GroupBuyDetailIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    GroupBuyRepository groupBuyRepository;

    @Autowired
    MutableClock clock;

    GroupBuy groupBuy;

    @BeforeEach
    void setUp() {
        cleanUp();
        Category category = categoryRepository.save(Category.create("피규어"));
        Product product = productRepository.save(Product.create(category, "건담", "설명", null, ItemCondition.NEW));
        LocalDateTime now = LocalDateTime.now(clock);
        groupBuy = groupBuyRepository.save(GroupBuy.create(product, "일본", 45000, 285000, 38000,
                ShippingFeeTiers.flat(28500),
                10, 30, 3, now.minusDays(10), now.minusDays(1)));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 배송 전에는 shippingStatus=NONE, deliveredAt=null (토큰 없이 200)")
    void beforeDelivery() throws Exception {
        mockMvc.perform(get("/api/group-buys/{id}", groupBuy.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shippingStatus").value("NONE"))
                .andExpect(jsonPath("$.data.deliveredAt").value(nullValue()));
    }

    @Test
    @DisplayName("2. 배송 완료되면 shippingStatus=DELIVERED와 deliveredAt이 함께 나온다")
    void afterDelivery() throws Exception {
        // 배송 단계 변경은 백엔드C API 담당이라 DB 값으로 배송 완료 상태를 만든다
        jdbcTemplate.update("update group_buy set status = 'SUCCESS', shipping_status = 'DELIVERED', delivered_at = ?"
                + " where group_buy_id = ?", Timestamp.valueOf(LocalDateTime.of(2026, 12, 20, 14, 30)), groupBuy.getId());

        mockMvc.perform(get("/api/group-buys/{id}", groupBuy.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shippingStatus").value("DELIVERED"))
                .andExpect(jsonPath("$.data.deliveredAt").value("2026-12-20T14:30:00"));
    }

    /** 다른 테스트에 영향이 없도록 FK 순서대로 지운다 */
    private void cleanUp() {
        jdbcTemplate.update("delete from payment_log");
        jdbcTemplate.update("delete from payment");
        jdbcTemplate.update("delete from order_item");
        jdbcTemplate.update("delete from orders");
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from product_image");
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
    }
}
