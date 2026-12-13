package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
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

/** 상품 목록 검색·필터·정렬 통합 테스트 (H2) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class ProductSearchIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    GroupBuyRepository groupBuyRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    MutableClock clock;

    Category figure;
    Category sneakers;
    Product gundam;      // 피규어, NEW, 공동구매 2건 (최근 것: 모집률 50%, 마감 10일 뒤)
    Product oldRobot;    // 피규어, USED, 공동구매 1건 (모집률 90%, 마감 3일 뒤)
    Product jordan;      // 신발, NEW, 단종, 공동구매 없음

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from product_image");
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();

        figure = categoryRepository.save(Category.create("피규어"));
        sneakers = categoryRepository.save(Category.create("신발"));

        gundam = productRepository.save(Product.create(figure, "Gundam RX-78", "설명", null, ItemCondition.NEW));
        oldRobot = productRepository.save(Product.create(figure, "빈티지 로봇", "설명", null, ItemCondition.USED));
        jordan = productRepository.save(Product.create(sneakers, "조던 1 레트로", "설명", null, ItemCondition.NEW));
        jdbcTemplate.update("update product set is_discontinued = true where product_id = ?", jordan.getId());
        jdbcTemplate.update("update product set avg_rating = 4.5, review_count = 3 where product_id = ?",
                oldRobot.getId());
        jdbcTemplate.update("update product set avg_rating = 4.5, review_count = 10 where product_id = ?",
                jordan.getId());

        GroupBuy oldGundam = saveGroupBuy(gundam, 30000, 10, 9);
        jdbcTemplate.update("update group_buy set status = 'FAILED' where group_buy_id = ?", oldGundam.getId());
        GroupBuy latestGundam = saveGroupBuy(gundam, 45000, 10, 10);
        setParticipantCount(latestGundam, 5);
        GroupBuy robotGroupBuy = saveGroupBuy(oldRobot, 20000, 10, 3);
        setParticipantCount(robotGroupBuy, 9);
    }

    @Test
    @DisplayName("1. 토큰 없이 200, 기본 size 12, 최신순")
    void defaultList() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.size").value(12))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        contains(jordan.getId().intValue(), oldRobot.getId().intValue(), gundam.getId().intValue())));
    }

    @Test
    @DisplayName("2. 대표 공동구매는 가장 최근 1건, 공동구매가 없으면 null")
    void representativeGroupBuy() throws Exception {
        mockMvc.perform(get("/api/products").param("keyword", "gundam"))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].groupBuy.status").value("OPEN"))
                .andExpect(jsonPath("$.data.content[0].groupBuy.itemPrice").value(45000))
                .andExpect(jsonPath("$.data.content[0].groupBuy.participantCount").value(5))
                .andExpect(jsonPath("$.data.content[0].groupBuy.achievementRate").value(50))
                .andExpect(jsonPath("$.data.content[0].groupBuy.dDay").value(10));

        mockMvc.perform(get("/api/products").param("keyword", "조던"))
                .andExpect(jsonPath("$.data.content[0].groupBuy").value(nullValue()));
    }

    @Test
    @DisplayName("3. 검색어(상품명, 대소문자 무시)·카테고리·상태·단종·공동구매 상태 필터")
    void filters() throws Exception {
        mockMvc.perform(get("/api/products").param("keyword", "  GUNDAM "))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(gundam.getId().intValue())));
        mockMvc.perform(get("/api/products").param("categoryId", sneakers.getId().toString()))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(jordan.getId().intValue())));
        mockMvc.perform(get("/api/products").param("itemCondition", "USED"))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(oldRobot.getId().intValue())));
        mockMvc.perform(get("/api/products").param("discontinued", "true"))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(jordan.getId().intValue())));
        mockMvc.perform(get("/api/products").param("groupBuyStatus", "OPEN"))
                .andExpect(jsonPath("$.data.totalElements").value(2));
        // gundam의 FAILED 공동구매는 대표가 아니므로 걸리지 않는다
        mockMvc.perform(get("/api/products").param("groupBuyStatus", "FAILED"))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("4. 모집률순·마감 임박순은 공동구매 없는 상품이 맨 뒤, 평점순은 리뷰 수로 동점 처리")
    void sorting() throws Exception {
        mockMvc.perform(get("/api/products").param("sortBy", "ACHIEVEMENT_RATE"))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        contains(oldRobot.getId().intValue(), gundam.getId().intValue(), jordan.getId().intValue())));
        mockMvc.perform(get("/api/products").param("sortBy", "DEADLINE"))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        contains(oldRobot.getId().intValue(), gundam.getId().intValue(), jordan.getId().intValue())));
        mockMvc.perform(get("/api/products").param("sortBy", "RATING"))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        contains(jordan.getId().intValue(), oldRobot.getId().intValue(), gundam.getId().intValue())));
    }

    @Test
    @DisplayName("5. 페이징: size=2면 2개와 hasNext=true")
    void paging() throws Exception {
        mockMvc.perform(get("/api/products").param("size", "2"))
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.hasNext").value(true));
    }

    @Test
    @DisplayName("6. 잘못된 sortBy는 400 COMMON")
    void invalidSort() throws Exception {
        mockMvc.perform(get("/api/products").param("sortBy", "ABC"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("7. 마감 임박순: 마감 시각이 지난 공동구매는 마감 전 공동구매 뒤, 공동구매 없는 상품은 맨 뒤")
    void deadlineSortPutsExpiredBehind() throws Exception {
        Product expired = saveProductWithExpiredOpenGroupBuy();

        mockMvc.perform(get("/api/products").param("sortBy", "DEADLINE"))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(
                        oldRobot.getId().intValue(), gundam.getId().intValue(),
                        expired.getId().intValue(), jordan.getId().intValue())));
    }

    @Test
    @DisplayName("8. groupBuyStatus=OPEN은 상태가 OPEN이어도 마감 시각이 지났으면 제외")
    void openFilterExcludesExpired() throws Exception {
        Product expired = saveProductWithExpiredOpenGroupBuy();

        mockMvc.perform(get("/api/products").param("groupBuyStatus", "OPEN"))
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        contains(oldRobot.getId().intValue(), gundam.getId().intValue())));

        // 필터 없이 보면 마감 지난 상품도 나오고, 대표 공동구매 상태는 그대로 OPEN
        mockMvc.perform(get("/api/products").param("keyword", "마감 지난"))
                .andExpect(jsonPath("$.data.content[0].productId").value(expired.getId().intValue()))
                .andExpect(jsonPath("$.data.content[0].groupBuy.status").value("OPEN"))
                .andExpect(jsonPath("$.data.content[0].groupBuy.dDay").value(-1));
    }

    @Test
    @DisplayName("9. Swagger 문서: GET /api/products에 sort는 없고 page(기본 0)·size(기본 12)는 있다")
    void swaggerHidesSortParam() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode parameters = objectMapper.readTree(body).at("/paths/~1api~1products/get/parameters");

        Map<String, JsonNode> byName = new HashMap<>();
        parameters.forEach(parameter -> byName.put(parameter.get("name").asText(), parameter));

        assertThat(byName).doesNotContainKey("sort");
        assertThat(byName).containsKeys("keyword", "categoryId", "country", "itemCondition", "discontinued",
                "groupBuyStatus", "sortBy", "page", "size");
        assertThat(byName.get("page").at("/schema/default").asInt()).isEqualTo(0);
        assertThat(byName.get("size").at("/schema/default").asInt()).isEqualTo(12);

        // 원산지 필터: 한글 국가명 예시, 정렬 값에 REMAINING
        assertThat(byName.get("country").get("example").asText()).isEqualTo("일본");
        assertThat(byName.get("sortBy").at("/schema/enum").toString()).contains("REMAINING", "RATING");

        // 상품 상태 필터 설명과 예시
        assertThat(byName.get("itemCondition").get("description").asText())
                .contains("NEW(신상)", "USED(중고)", "비우면 전체");
        assertThat(byName.get("discontinued").get("description").asText())
                .contains("true면 단종만", "false면 판매 중만", "비우면 전체");
        assertThat(objectMapper.readTree(body).at("/paths/~1api~1products/get/description").asText())
                .contains("?itemCondition=USED&discontinued=true");
        // 공동구매 추가 코드 GROUP_BUY_004는 장바구니 담기 응답 설명에 명시
        assertThat(objectMapper.readTree(body).at("/paths/~1api~1cart-items/post/responses/400/description").asText())
                .contains("GROUP_BUY_004");
    }

    @Test
    @DisplayName("10. 숨긴 sort 값이 들어와도 무시하고 sortBy 기준으로 정렬한다")
    void sortParamIsIgnored() throws Exception {
        mockMvc.perform(get("/api/products").param("sort", "id,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        contains(jordan.getId().intValue(), oldRobot.getId().intValue(), gundam.getId().intValue())));
    }

    @Test
    @DisplayName("11. 없는 categoryId는 404 CATEGORY_001, Swagger 응답 설명에도 표시")
    void unknownCategory() throws Exception {
        mockMvc.perform(get("/api/products").param("categoryId", "999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("CATEGORY_001"))
                .andExpect(jsonPath("$.message").value("카테고리를 찾을 수 없습니다."));

        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode responses = objectMapper.readTree(body).at("/paths/~1api~1products/get/responses");
        assertThat(responses.at("/404/description").asText()).isEqualTo("CATEGORY_001: 존재하지 않는 카테고리");
        assertThat(responses.has("200")).isTrue();
    }

    @Test
    @DisplayName("12. 시계를 마감 뒤로 보내면 OPEN 필터에서 빠지고 마감 임박순에서 뒤로 간다")
    void expiresWhenClockPassesEndAt() throws Exception {
        LocalDateTime now = LocalDateTime.now(clock);
        Product soon = productRepository.save(Product.create(figure, "곧 마감 피규어", "설명", null, ItemCondition.NEW));
        LocalDateTime endAt = now.plusHours(1);
        groupBuyRepository.save(GroupBuy.create(soon, "일본", 10000, 50000, 20000,
                ShippingFeeTiers.flat(5000), 10, 100, 10,
                now.minusDays(1), endAt));
        long expectedDDay = ChronoUnit.DAYS.between(now.toLocalDate(), endAt.toLocalDate());

        // 마감 1시간 전: 모집 중이고 마감이 가장 가깝다
        mockMvc.perform(get("/api/products").param("groupBuyStatus", "OPEN"))
                .andExpect(jsonPath("$.data.totalElements").value(3));
        mockMvc.perform(get("/api/products").param("sortBy", "DEADLINE"))
                .andExpect(jsonPath("$.data.content[0].productId").value(soon.getId().intValue()))
                .andExpect(jsonPath("$.data.content[0].groupBuy.dDay").value(expectedDDay));

        clock.advance(Duration.ofHours(2));

        // 마감 1시간 뒤: OPEN 필터에서 빠지고, 마감 전 상품들 뒤 · 공동구매 없는 상품 앞
        mockMvc.perform(get("/api/products").param("groupBuyStatus", "OPEN"))
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        contains(oldRobot.getId().intValue(), gundam.getId().intValue())));
        mockMvc.perform(get("/api/products").param("sortBy", "DEADLINE"))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(
                        oldRobot.getId().intValue(), gundam.getId().intValue(),
                        soon.getId().intValue(), jordan.getId().intValue())));
    }

    @Test
    @DisplayName("13. country: 대표 공동구매의 원산지와 정확히 같은 상품만, 공백은 무시, 공동구매 없는 상품은 빠짐")
    void countryFilter() throws Exception {
        Product nike = productRepository.save(Product.create(sneakers, "나이키 덩크", "설명", null, ItemCondition.NEW));
        GroupBuy nikeGroupBuy = saveGroupBuy(nike, 120000, 10, 5);
        jdbcTemplate.update("update group_buy set origin_country = '미국' where group_buy_id = ?", nikeGroupBuy.getId());
        // gundam의 예전(대표가 아닌) 공동구매만 미국 → 미국 필터에 걸리면 안 된다
        jdbcTemplate.update("update group_buy set origin_country = '미국' where group_buy_id = ?",
                firstGroupBuyIdOf(gundam));

        mockMvc.perform(get("/api/products").param("country", "미국"))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(nike.getId().intValue())))
                .andExpect(jsonPath("$.data.content[0].groupBuy.originCountry").value("미국"));
        mockMvc.perform(get("/api/products").param("country", " 일본 "))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        contains(oldRobot.getId().intValue(), gundam.getId().intValue())));
        // 정확히 일치만 (부분 일치 안 함)
        mockMvc.perform(get("/api/products").param("country", "일"))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("14. REMAINING: 진행 중(남은 수량 적은 순) → 끝남(품절·마감 지남) → 공동구매 없음")
    void remainingSort() throws Exception {
        setCurrentCount(gundam, 70);    // 남은 30
        setCurrentCount(oldRobot, 95);  // 남은 5
        Product soldOut = productRepository.save(Product.create(figure, "품절 피규어", "설명", null, ItemCondition.NEW));
        saveGroupBuy(soldOut, 10000, 10, 5);
        setCurrentCount(soldOut, 100);  // 남은 0 (품절)
        Product expired = saveProductWithExpiredOpenGroupBuy();
        setCurrentCount(expired, 99);   // 남은 1이지만 마감 지남

        mockMvc.perform(get("/api/products").param("sortBy", "REMAINING"))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(
                        oldRobot.getId().intValue(), gundam.getId().intValue(),
                        soldOut.getId().intValue(), expired.getId().intValue(), jordan.getId().intValue())))
                .andExpect(jsonPath("$.data.content[0].groupBuy.remainingQuantity").value(5));
    }

    @Test
    @DisplayName("15. REMAINING: 시계를 마감 뒤로 보내면 남은 수량이 가장 적어도 끝난 묶음으로 간다")
    void remainingSortMovesExpiredBehind() throws Exception {
        setCurrentCount(gundam, 70);
        setCurrentCount(oldRobot, 95);
        LocalDateTime now = LocalDateTime.now(clock);
        Product soon = productRepository.save(Product.create(figure, "곧 마감 피규어", "설명", null, ItemCondition.NEW));
        groupBuyRepository.save(GroupBuy.create(soon, "일본", 10000, 50000, 20000,
                ShippingFeeTiers.flat(5000), 10, 100, 10,
                now.minusDays(1), now.plusHours(1)));
        setCurrentCount(soon, 98);      // 남은 2

        mockMvc.perform(get("/api/products").param("sortBy", "REMAINING"))
                .andExpect(jsonPath("$.data.content[0].productId").value(soon.getId().intValue()));

        clock.advance(Duration.ofHours(2));

        mockMvc.perform(get("/api/products").param("sortBy", "REMAINING"))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(
                        oldRobot.getId().intValue(), gundam.getId().intValue(),
                        soon.getId().intValue(), jordan.getId().intValue())));
    }

    @Test
    @DisplayName("16. 한정 수량이 다 팔려 일찍 마감된 공동구매(C29, end_at은 미래)는 OPEN 필터에서 빠지고 마감 임박순·남은 수량순에서 끝난 묶음으로 간다")
    void soldOutClosedEarlyGoesBehind() throws Exception {
        Product closedEarly = productRepository.save(
                Product.create(figure, "매진 마감 피규어", "설명", null, ItemCondition.NEW));
        GroupBuy groupBuy = saveGroupBuy(closedEarly, 10000, 10, 1); // 마감 1일 뒤 (가장 임박)
        jdbcTemplate.update("update group_buy set current_count = 100, participant_count = 10, status = 'SUCCESS'"
                + " where group_buy_id = ?", groupBuy.getId());

        mockMvc.perform(get("/api/products").param("groupBuyStatus", "OPEN"))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        contains(oldRobot.getId().intValue(), gundam.getId().intValue())));
        mockMvc.perform(get("/api/products").param("groupBuyStatus", "SUCCESS"))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(closedEarly.getId().intValue())));
        mockMvc.perform(get("/api/products").param("sortBy", "DEADLINE"))
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(
                        oldRobot.getId().intValue(), gundam.getId().intValue(),
                        closedEarly.getId().intValue(), jordan.getId().intValue())));
        mockMvc.perform(get("/api/products").param("sortBy", "REMAINING")) // 남은 수량이 같으면 최신 상품 먼저
                .andExpect(jsonPath("$.data.content[*].productId").value(contains(
                        oldRobot.getId().intValue(), gundam.getId().intValue(),
                        closedEarly.getId().intValue(), jordan.getId().intValue())));
    }

    /** 상품의 대표(가장 최근) 공동구매 판매 수량을 바꾼다 (판매 증가는 백엔드C 주문 담당이라 DB 값으로 준비) */
    private void setCurrentCount(Product target, int currentCount) {
        Long latestId = jdbcTemplate.queryForObject(
                "select max(group_buy_id) from group_buy where product_id = ?", Long.class, target.getId());
        jdbcTemplate.update("update group_buy set current_count = ? where group_buy_id = ?", currentCount, latestId);
    }

    private Long firstGroupBuyIdOf(Product target) {
        return jdbcTemplate.queryForObject(
                "select min(group_buy_id) from group_buy where product_id = ?", Long.class, target.getId());
    }

    /** 상태는 OPEN인데 마감 시각(어제)이 지난 공동구매를 가진 상품 (마감 처리 스케줄러가 아직 없는 상황) */
    private Product saveProductWithExpiredOpenGroupBuy() {
        Product expired = productRepository.save(
                Product.create(figure, "마감 지난 피규어", "설명", null, ItemCondition.NEW));
        groupBuyRepository.save(GroupBuy.create(expired, "일본", 10000, 50000, 20000,
                ShippingFeeTiers.flat(5000), 10, 100, 10,
                LocalDateTime.now(clock).minusDays(10), LocalDate.now(clock).minusDays(1).atTime(23, 0)));
        return expired;
    }

    private GroupBuy saveGroupBuy(Product product, int itemPrice, int targetCount, int endInDays) {
        LocalDateTime endAt = LocalDate.now(clock).plusDays(endInDays).atTime(23, 0);
        return groupBuyRepository.save(GroupBuy.create(product, "일본", itemPrice, 50000, 20000,
                ShippingFeeTiers.flat((50000 + targetCount - 1) / targetCount),
                targetCount, 100, GroupBuy.maxAllowedPerMember(100, targetCount),
                LocalDateTime.now(clock).minusDays(1), endAt));
    }

    private void setParticipantCount(GroupBuy groupBuy, int count) {
        jdbcTemplate.update("update group_buy set participant_count = ? where group_buy_id = ?",
                count, groupBuy.getId());
    }
}
