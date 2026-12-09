package com.shop.domain.product;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.support.MutableClock;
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

/** 배송비 절감 필드(목록 카드·상세·공동구매)와 상품 상세의 대표 공동구매 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class ProductSavingIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired MutableClock clock;
    @Autowired CategoryRepository categoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired GroupBuyRepository groupBuyRepository;

    Product figure;
    Product tumbler;
    GroupBuy openGroupBuy;

    @BeforeEach
    void setUp() {
        cleanUp();
        Category category = categoryRepository.save(Category.create("피규어"));
        figure = productRepository.save(Product.create(category, "한정 피규어", "설명", null, ItemCondition.NEW));
        tumbler = productRepository.save(Product.create(category, "텀블러", "설명", null, ItemCondition.NEW));
        LocalDateTime now = LocalDateTime.now(clock);
        // 지난번 공동구매(실패) → 이번 공동구매(모집 중). 대표는 최근 1건
        GroupBuy failed = groupBuyRepository.save(GroupBuy.create(figure, "일본", 45000, 150000, 28000,
                15, 40, now.minusDays(30), now.minusDays(20)));
        jdbcTemplate.update("update group_buy set status = 'FAILED' where group_buy_id = ?", failed.getId());
        openGroupBuy = groupBuyRepository.save(GroupBuy.create(figure, "일본", 45000, 190000, 38000,
                20, 50, now.minusDays(1), now.plusDays(10)));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 상품 상세에 대표 공동구매(최근 1건, 모집 중)와 절감 필드: 개별 38,000 → 1인 9,500, 28,500원, 75%")
    void detailGroupBuy() throws Exception {
        mockMvc.perform(get("/api/products/{id}", figure.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groupBuy.groupBuyId").value(openGroupBuy.getId()))
                .andExpect(jsonPath("$.data.groupBuy.status").value("OPEN"))
                .andExpect(jsonPath("$.data.groupBuy.originCountry").value("일본"))
                .andExpect(jsonPath("$.data.groupBuy.soloShippingFee").value(38000))
                .andExpect(jsonPath("$.data.groupBuy.perPersonShippingFee").value(9500))
                .andExpect(jsonPath("$.data.groupBuy.savedShippingFee").value(28500))
                .andExpect(jsonPath("$.data.groupBuy.savingRate").value(75))
                .andExpect(jsonPath("$.data.groupBuy.dDay").value(10));
    }

    @Test
    @DisplayName("2. 공동구매가 없는 상품의 상세 groupBuy는 null")
    void detailWithoutGroupBuy() throws Exception {
        mockMvc.perform(get("/api/products/{id}", tumbler.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groupBuy").value(nullValue()));
    }

    @Test
    @DisplayName("3. 상품 목록 카드에 개별 배송비·절감액·절감률")
    void listCard() throws Exception {
        mockMvc.perform(get("/api/products").param("keyword", "피규어"))
                .andExpect(jsonPath("$.data.content[0].groupBuy.soloShippingFee").value(38000))
                .andExpect(jsonPath("$.data.content[0].groupBuy.savedShippingFee").value(28500))
                .andExpect(jsonPath("$.data.content[0].groupBuy.savingRate").value(75));
    }

    @Test
    @DisplayName("4. 공동구매 목록·상세에도 절감 필드")
    void groupBuyApis() throws Exception {
        mockMvc.perform(get("/api/group-buys").param("status", "OPEN"))
                .andExpect(jsonPath("$.data.content[0].groupBuyId").value(openGroupBuy.getId()))
                .andExpect(jsonPath("$.data.content[0].soloShippingFee").value(38000))
                .andExpect(jsonPath("$.data.content[0].savedShippingFee").value(28500))
                .andExpect(jsonPath("$.data.content[0].savingRate").value(75));
        mockMvc.perform(get("/api/group-buys/{id}", openGroupBuy.getId()))
                .andExpect(jsonPath("$.data.savedShippingFee").value(28500))
                .andExpect(jsonPath("$.data.savingRate").value(75));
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
        jdbcTemplate.update("delete from member");
    }
}
