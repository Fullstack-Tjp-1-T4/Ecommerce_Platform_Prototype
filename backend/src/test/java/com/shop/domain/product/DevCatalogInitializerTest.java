package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.domain.cart.repository.CartItemRepository;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.member.service.DevUserInitializer;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.product.service.DevCatalogInitializer;
import com.shop.support.MutableClock;
import jakarta.persistence.EntityManager;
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
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/** dev 프로필 시연 데이터 (DevCatalogInitializer). test 프로필에서는 빈이 없으므로 직접 만들어 실행한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class DevCatalogInitializerTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired EntityManager entityManager;
    @Autowired MutableClock clock;
    @Autowired CategoryRepository categoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired GroupBuyRepository groupBuyRepository;
    @Autowired CartItemRepository cartItemRepository;
    @Autowired MemberRepository memberRepository;

    DevCatalogInitializer initializer;

    @BeforeEach
    void setUp() {
        cleanUp();
        initializer = new DevCatalogInitializer(categoryRepository, productRepository, groupBuyRepository,
                cartItemRepository, memberRepository, jdbcTemplate, entityManager, clock);
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 카테고리 4 · 상품 11 · 공동구매 10건(OPEN 5, SUCCESS 3, FAILED 2), 배송 단계 READY·SHIPPING·DELIVERED")
    void seedCounts() {
        saveUser1();
        seed();

        assertThat(count("category")).isEqualTo(4);
        assertThat(count("product")).isEqualTo(11);
        assertThat(count("group_buy")).isEqualTo(10);
        assertThat(groupCounts("status")).containsExactlyInAnyOrderEntriesOf(
                Map.of("OPEN", 5L, "SUCCESS", 3L, "FAILED", 2L));
        assertThat(jdbcTemplate.queryForList(
                "select shipping_status from group_buy where status = 'SUCCESS' order by shipping_status", String.class))
                .containsExactlyInAnyOrder("READY", "SHIPPING", "DELIVERED");
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from group_buy where shipping_status = 'DELIVERED' and delivered_at is not null",
                Long.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from group_buy where shipping_status = 'NONE' and status <> 'SUCCESS'",
                Long.class)).isEqualTo(7);
        assertThat(jdbcTemplate.queryForList("select thumbnail_url from product", String.class))
                .allSatisfy(url -> assertThat(url).startsWith("https://placehold.co/"));
    }

    @Test
    @DisplayName("2. 상품 목록 API: 상태 필터 OPEN 5·SUCCESS 3·FAILED 1, 단종 2, 프랑스 2, 마감 임박·남은 수량 1위")
    void listApi() throws Exception {
        seed();

        expectTotal(Map.of("groupBuyStatus", "OPEN"), 5);
        expectTotal(Map.of("groupBuyStatus", "SUCCESS"), 3);
        expectTotal(Map.of("groupBuyStatus", "FAILED"), 1);
        expectTotal(Map.of("discontinued", "true"), 2);
        expectTotal(Map.of("country", "프랑스"), 2);
        expectTotal(Map.of("itemCondition", "USED"), 3);
        expectTotal(Map.of(), 11);

        mockMvc.perform(get("/api/products").param("sortBy", "DEADLINE"))
                .andExpect(jsonPath("$.data.content[0].name").value("한정판 러닝화"));
        mockMvc.perform(get("/api/products").param("sortBy", "REMAINING"))
                .andExpect(jsonPath("$.data.content[0].name").value("빈티지 데님 재킷"))
                .andExpect(jsonPath("$.data.content[0].groupBuy.remainingQuantity").value(2));
        // 모집률순은 마감된 공동구매도 함께 정렬하므로(냄비 150%) 모집 중 필터와 같이 확인
        mockMvc.perform(get("/api/products").param("sortBy", "ACHIEVEMENT_RATE").param("groupBuyStatus", "OPEN"))
                .andExpect(jsonPath("$.data.content[0].name").value("한정판 러닝화"))
                .andExpect(jsonPath("$.data.content[0].groupBuy.achievementRate").value(120));
        // 같은 상품의 공동구매 2건 중 최근 1건(모집 중)이 보인다
        mockMvc.perform(get("/api/products").param("keyword", "핸드드립"))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].groupBuy.status").value("OPEN"));
        // 상세 화면 예시: 개별 38,000원 → 1인 9,500원
        mockMvc.perform(get("/api/products").param("keyword", "피규어"))
                .andExpect(jsonPath("$.data.content[0].groupBuy.perPersonShippingFee").value(9500));
    }

    @Test
    @DisplayName("3. user1이 있으면 장바구니 2건(모집 중 공동구매), 없으면 장바구니만 건너뜀")
    void cart() {
        seed();
        assertThat(count("cart_item")).isZero();
        assertThat(count("product")).isEqualTo(11);

        cleanUp();
        saveUser1();
        seed();
        assertThat(jdbcTemplate.queryForList("select g.status from cart_item c join group_buy g"
                + " on g.group_buy_id = c.group_buy_id", String.class)).containsExactly("OPEN", "OPEN");
    }

    @Test
    @DisplayName("4. 두 번 실행해도 그대로, 카테고리가 이미 있으면 건너뜀")
    void onlyWhenEmpty() {
        seed();
        seed();
        assertThat(count("product")).isEqualTo(11);
        assertThat(count("group_buy")).isEqualTo(10);

        cleanUp();
        categoryRepository.save(Category.create("기존 카테고리"));
        seed();
        assertThat(count("category")).isEqualTo(1);
        assertThat(count("product")).isZero();
    }

    @Test
    @DisplayName("5. 실행 프로필은 팀장님 시연 회원과 같은 조건 (dev에서만, prod·test 제외)")
    void profile() {
        assertThat(DevCatalogInitializer.class.getAnnotation(Profile.class).value())
                .containsExactly(DevUserInitializer.class.getAnnotation(Profile.class).value());
    }

    private void seed() {
        transactionTemplate.executeWithoutResult(status -> initializer.seed());
    }

    private void saveUser1() {
        memberRepository.save(Member.createUser("user1@test.com", "encoded", "테스트회원", "테스트회원1", null));
    }

    private void expectTotal(Map<String, String> params, int expected) throws Exception {
        var request = get("/api/products");
        params.forEach(request::param);
        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(expected));
    }

    private long count(String table) {
        return jdbcTemplate.queryForObject("select count(*) from " + table, Long.class);
    }

    private Map<String, Long> groupCounts(String column) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "select " + column + " as k, count(*) as c from group_buy group by " + column);
        return rows.stream().collect(java.util.stream.Collectors.toMap(
                r -> (String) r.get("k"), r -> ((Number) r.get("c")).longValue()));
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
