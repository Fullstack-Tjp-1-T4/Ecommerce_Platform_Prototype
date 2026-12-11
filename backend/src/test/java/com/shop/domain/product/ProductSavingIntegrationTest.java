package com.shop.domain.product;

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
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.review.entity.Review;
import com.shop.domain.review.repository.ReviewRepository;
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

/** 배송비 절감 필드(목록 카드·상세·공동구매), 상품 상세의 대표 공동구매와 평점 분포 */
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
    @Autowired MemberRepository memberRepository;
    @Autowired ReviewRepository reviewRepository;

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
                ShippingFeeTiers.flat(10000),
                15, 40, 2, now.minusDays(30), now.minusDays(20)));
        jdbcTemplate.update("update group_buy set status = 'FAILED' where group_buy_id = ?", failed.getId());
        openGroupBuy = groupBuyRepository.save(GroupBuy.create(figure, "일본", 45000, 190000, 38000,
                ShippingFeeTiers.flat(9500),
                20, 50, 2, now.minusDays(1), now.plusDays(10)));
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

    @Test
    @DisplayName("5. 상품 상세 평점 분포: 리뷰 5·5·4·1 → 5칸(5점 2개 50%, 4점 1개 25%, 1점 1개 25%), 다른 상품 리뷰는 안 셈")
    void ratingDistribution() throws Exception {
        Member member = memberRepository.save(Member.createUser("buyer@test.com", "encoded", "구매자", "구매자닉", null));
        // 분포 집계만 확인하므로 리뷰를 직접 저장한다 (작성 조건은 ReviewPurchaseIntegrationTest에서 확인)
        long orderItemId = 1000;
        for (int rating : new int[]{5, 5, 4, 1}) {
            reviewRepository.save(Review.create(member, figure, orderItemId++, rating, "후기"));
        }
        reviewRepository.save(Review.create(member, tumbler, orderItemId, 3, "다른 상품"));

        mockMvc.perform(get("/api/products/{id}", figure.getId()))
                .andExpect(jsonPath("$.data.ratingDistribution.length()").value(5))
                .andExpect(jsonPath("$.data.ratingDistribution[0].rating").value(5))
                .andExpect(jsonPath("$.data.ratingDistribution[0].count").value(2))
                .andExpect(jsonPath("$.data.ratingDistribution[0].percent").value(50))
                .andExpect(jsonPath("$.data.ratingDistribution[1].count").value(1))
                .andExpect(jsonPath("$.data.ratingDistribution[1].percent").value(25))
                .andExpect(jsonPath("$.data.ratingDistribution[2].count").value(0))
                .andExpect(jsonPath("$.data.ratingDistribution[3].count").value(0))
                .andExpect(jsonPath("$.data.ratingDistribution[4].rating").value(1))
                .andExpect(jsonPath("$.data.ratingDistribution[4].percent").value(25));
    }

    @Test
    @DisplayName("6. 리뷰가 없으면 평점 분포 5칸 모두 0")
    void emptyRatingDistribution() throws Exception {
        mockMvc.perform(get("/api/products/{id}", tumbler.getId()))
                .andExpect(jsonPath("$.data.ratingDistribution.length()").value(5))
                .andExpect(jsonPath("$.data.ratingDistribution[*].count", org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is(0))));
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
