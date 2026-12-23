package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.dto.GroupBuyCreateRequest;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.service.RemoteAreaShippableBackfill;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.support.MutableClock;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 배송지 필터 (제주·도서산간 배송 가능 여부): 공동구매 remoteAreaShippable(기본 true),
 * 상품 목록 shippingRegion=DOMESTIC(전체)·REMOTE(대표 공동구매가 배송 가능인 것만), 기존 행 보정
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class ShippingRegionFilterIntegrationTest {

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
    RemoteAreaShippableBackfill backfill;

    @Autowired
    MutableClock clock;

    Category category;
    String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        adminToken = login("admin@test.com");
        category = categoryRepository.save(Category.create("음반"));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 등록 요청에 remoteAreaShippable을 빼면 true로 저장되고 공동구매 목록·상세·상품 목록 응답에 true")
    void defaultTrue() throws Exception {
        Product product = product("시티팝 LP");

        long groupBuyId = createGroupBuy(product, null);

        assertThat(storedValue(groupBuyId)).isTrue();
        mockMvc.perform(get("/api/group-buys/{id}", groupBuyId))
                .andExpect(jsonPath("$.data.remoteAreaShippable").value(true));
        mockMvc.perform(get("/api/group-buys").param("productId", product.getId().toString()))
                .andExpect(jsonPath("$.data.content[0].remoteAreaShippable").value(true));
        mockMvc.perform(get("/api/products"))
                .andExpect(jsonPath("$.data.content[0].groupBuy.remoteAreaShippable").value(true));
    }

    @Test
    @DisplayName("2. remoteAreaShippable=false로 등록하면 false로 저장되고 응답에도 false, 기존 응답 필드는 그대로")
    void createFalse() throws Exception {
        Product product = product("재즈 LP");

        long groupBuyId = createGroupBuy(product, false);

        assertThat(storedValue(groupBuyId)).isFalse();
        mockMvc.perform(get("/api/group-buys/{id}", groupBuyId))
                .andExpect(jsonPath("$.data.remoteAreaShippable").value(false))
                .andExpect(jsonPath("$.data.originCountry").value("일본"))
                .andExpect(jsonPath("$.data.perPersonShippingFee").value(28500));
        mockMvc.perform(get("/api/group-buys").param("productId", product.getId().toString()))
                .andExpect(jsonPath("$.data.content[0].remoteAreaShippable").value(false));
        mockMvc.perform(get("/api/products/{id}", product.getId()))
                .andExpect(jsonPath("$.data.groupBuy.remoteAreaShippable").value(false));
    }

    @Test
    @DisplayName("3. 자동 오픈(필드 없는 요청 생성자)·dev 시연 데이터(GroupBuy.create 기본) 경로는 true")
    void otherPathsDefaultTrue() {
        LocalDateTime now = LocalDateTime.now(clock);
        GroupBuyCreateRequest autoOpenRequest = new GroupBuyCreateRequest(1L, "일본", 45000, 120000, 25000,
                15000, 10000, 6000, 10, 30, 3, now, now.plusDays(7));
        assertThat(autoOpenRequest.remoteAreaShippable()).isTrue();

        GroupBuy seeded = saveGroupBuy(product("시연 상품"), "일본");
        assertThat(seeded.isRemoteAreaShippable()).isTrue();
        assertThat(storedValue(seeded.getId())).isTrue();
    }

    @Test
    @DisplayName("4. REMOTE는 대표(가장 최근) 공동구매가 배송 가능인 상품만: 배송 불가·공동구매 없음·최신이 불가인 상품은 빠짐")
    void remoteFilter() throws Exception {
        Product shippable = product("가능 상품");
        saveGroupBuy(shippable, "일본", true);
        Product notShippable = product("불가 상품");
        saveGroupBuy(notShippable, "일본", false);
        product("공동구매 없는 상품");
        Product latestFalse = product("예전엔 가능, 지금은 불가");
        saveGroupBuy(latestFalse, "일본", true);
        saveGroupBuy(latestFalse, "일본", false);
        Product latestTrue = product("예전엔 불가, 지금은 가능");
        saveGroupBuy(latestTrue, "미국", false);
        saveGroupBuy(latestTrue, "미국", true);

        mockMvc.perform(get("/api/products").param("shippingRegion", "REMOTE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        containsInAnyOrder(shippable.getId().intValue(), latestTrue.getId().intValue())))
                .andExpect(jsonPath("$.data.content[*].groupBuy.remoteAreaShippable").value(
                        containsInAnyOrder(true, true)));
    }

    @Test
    @DisplayName("5. DOMESTIC은 파라미터를 뺀 전체와 같다 (공동구매 없는 상품·배송 불가 상품 포함)")
    void domesticEqualsAll() throws Exception {
        saveGroupBuy(product("가능 상품"), "일본", true);
        saveGroupBuy(product("불가 상품"), "일본", false);
        product("공동구매 없는 상품");

        List<Integer> all = productIds(mockMvc.perform(get("/api/products")));
        List<Integer> domestic = productIds(mockMvc.perform(get("/api/products").param("shippingRegion", "DOMESTIC")));

        assertThat(all).hasSize(3);
        assertThat(domestic).containsExactlyElementsOf(all);
    }

    @Test
    @DisplayName("6. 잘못된 shippingRegion(JEJU, 소문자 remote)은 400 COMMON_001")
    void invalidValue() throws Exception {
        for (String value : new String[]{"JEJU", "remote"}) {
            mockMvc.perform(get("/api/products").param("shippingRegion", value))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_001"));
        }
    }

    @Test
    @DisplayName("7. 기존 행 보정: 열이 생기기 전 행(NULL)은 보정 전에도 true로 보이고 REMOTE에 포함, 보정 후 true로 저장 (false 행은 그대로, 다시 돌면 0건)")
    void backfillExistingRows() throws Exception {
        Product legacy = product("기존 상품");
        GroupBuy legacyGroupBuy = saveGroupBuy(legacy, "일본", true);
        Product blocked = product("배송 불가 상품");
        GroupBuy blockedGroupBuy = saveGroupBuy(blocked, "일본", false);
        // ddl-auto: update가 열을 붙인 직후의 기존 행 = NULL
        jdbcTemplate.update("update group_buy set remote_area_shippable = null where group_buy_id = ?",
                legacyGroupBuy.getId());
        assertThat(storedValue(legacyGroupBuy.getId())).isNull();

        mockMvc.perform(get("/api/group-buys/{id}", legacyGroupBuy.getId()))
                .andExpect(jsonPath("$.data.remoteAreaShippable").value(true));
        mockMvc.perform(get("/api/products").param("shippingRegion", "REMOTE"))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].productId").value(legacy.getId().intValue()));

        assertThat(backfill.backfill()).isEqualTo(1);
        assertThat(storedValue(legacyGroupBuy.getId())).isTrue();
        assertThat(storedValue(blockedGroupBuy.getId())).isFalse();
        assertThat(backfill.backfill()).isZero();
    }

    @Test
    @DisplayName("8. 다른 필터와 함께: REMOTE + country·groupBuyStatus·keyword가 모두 적용된다")
    void combinedWithOtherFilters() throws Exception {
        Product jpOpen = product("일본 LP 가능");
        saveGroupBuy(jpOpen, "일본", true);
        saveGroupBuy(product("일본 LP 불가"), "일본", false);
        Product usOpen = product("미국 LP 가능");
        saveGroupBuy(usOpen, "미국", true);
        Product jpClosed = product("일본 CD 가능 마감");
        GroupBuy closed = saveGroupBuy(jpClosed, "일본", true);
        jdbcTemplate.update("update group_buy set status = 'FAILED' where group_buy_id = ?", closed.getId());

        mockMvc.perform(get("/api/products").param("shippingRegion", "REMOTE").param("country", "일본"))
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        containsInAnyOrder(jpOpen.getId().intValue(), jpClosed.getId().intValue())));
        mockMvc.perform(get("/api/products").param("shippingRegion", "REMOTE").param("country", "일본")
                        .param("groupBuyStatus", GroupBuyStatus.OPEN.name()))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].productId").value(jpOpen.getId().intValue()));
        mockMvc.perform(get("/api/products").param("shippingRegion", "REMOTE").param("keyword", "lp"))
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        containsInAnyOrder(jpOpen.getId().intValue(), usOpen.getId().intValue())));
        mockMvc.perform(get("/api/products").param("shippingRegion", "DOMESTIC").param("country", "일본"))
                .andExpect(jsonPath("$.data.totalElements").value(3));
    }

    private Boolean storedValue(Long groupBuyId) {
        return jdbcTemplate.queryForObject(
                "select remote_area_shippable from group_buy where group_buy_id = ?", Boolean.class, groupBuyId);
    }

    private List<Integer> productIds(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<Integer> ids = new ArrayList<>();
        for (JsonNode row : objectMapper.readTree(body).at("/data/content")) {
            ids.add(row.get("productId").asInt());
        }
        return ids;
    }

    private Product product(String name) {
        return productRepository.save(Product.create(category, name, "설명", null, ItemCondition.NEW));
    }

    private GroupBuy saveGroupBuy(Product product, String originCountry) {
        LocalDateTime now = LocalDateTime.now(clock);
        return groupBuyRepository.save(GroupBuy.create(product, originCountry, 30000, 50000, 20000,
                ShippingFeeTiers.flat(5000), 10, 30, 3, now.minusDays(1), now.plusDays(7)));
    }

    private GroupBuy saveGroupBuy(Product product, String originCountry, boolean remoteAreaShippable) {
        LocalDateTime now = LocalDateTime.now(clock);
        return groupBuyRepository.save(GroupBuy.create(product, originCountry, 30000, 50000, 20000,
                ShippingFeeTiers.flat(5000), 10, 30, 3, now.minusDays(1), now.plusDays(7), remoteAreaShippable));
    }

    /** 관리자 등록 API. remoteAreaShippable이 null이면 요청 본문에서 뺀다 */
    private long createGroupBuy(Product product, Boolean remoteAreaShippable) throws Exception {
        LocalDateTime start = LocalDateTime.now(clock);
        Map<String, Object> body = new HashMap<>();
        body.put("productId", product.getId());
        body.put("originCountry", "일본");
        body.put("itemPrice", 45000);
        body.put("totalShippingFee", 285000);
        body.put("soloShippingFee", 38000);
        body.put("shippingFeeTier1", 28500);
        body.put("shippingFeeTier2", 28500);
        body.put("shippingFeeTier3", 28500);
        body.put("targetCount", 10);
        body.put("maxCount", 30);
        body.put("maxPerMember", 3);
        body.put("startAt", start.withNano(0).toString());
        body.put("endAt", start.plusDays(7).withNano(0).toString());
        if (remoteAreaShippable != null) {
            body.put("remoteAreaShippable", remoteAreaShippable);
        }
        String response = mockMvc.perform(post("/api/admin/group-buys")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(response).at("/data").asLong();
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    /** 다른 테스트에 영향이 없도록 FK 순서대로 지운다 */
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
