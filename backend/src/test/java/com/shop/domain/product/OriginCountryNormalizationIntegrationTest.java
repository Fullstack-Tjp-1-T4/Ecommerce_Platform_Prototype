package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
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

/**
 * 원산지 정리: (a) 공동구매 등록 때 originCountry 앞뒤 공백 제거,
 * (b) 상품 목록 country 필터는 앞뒤 공백·대소문자를 무시하고 값이 같은 것만 (부분 일치 안 함)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class OriginCountryNormalizationIntegrationTest {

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
    @DisplayName("(a)-1. 관리자 공동구매 등록에서 originCountry \"  일본  \"은 \"일본\"으로 저장되고 응답·필터에도 \"일본\"")
    void createTrimsOriginCountry() throws Exception {
        Product product = product("시티팝 LP");

        String body = createGroupBuy(product, "  일본  ")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long groupBuyId = objectMapper.readTree(body).at("/data").asLong();

        assertThat(jdbcTemplate.queryForObject(
                "select origin_country from group_buy where group_buy_id = ?", String.class, groupBuyId))
                .isEqualTo("일본");
        mockMvc.perform(get("/api/group-buys/{id}", groupBuyId))
                .andExpect(jsonPath("$.data.originCountry").value("일본"));
        mockMvc.perform(get("/api/products").param("country", "일본"))
                .andExpect(jsonPath("$.data.content[*].productId").value(
                        containsInAnyOrder(product.getId().intValue())));
    }

    @Test
    @DisplayName("(a)-2. 공백만 있는 originCountry는 지금처럼 400 COMMON_001 (공백을 지운 빈 값으로 저장되지 않음)")
    void blankOriginCountryStillRejected() throws Exception {
        Product product = product("시티팝 LP");

        createGroupBuy(product, "   ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        assertThat(groupBuyRepository.count()).isZero();
    }

    @Test
    @DisplayName("(a)-3. 자동 오픈·예시 데이터처럼 GroupBuy.create를 직접 부르는 경로도 앞뒤 공백을 지운다")
    void entityCreateTrimsOriginCountry() {
        GroupBuy groupBuy = saveGroupBuy(product("재즈 LP"), "\t미국 ");

        assertThat(groupBuy.getOriginCountry()).isEqualTo("미국");
        assertThat(jdbcTemplate.queryForObject(
                "select origin_country from group_buy where group_buy_id = ?", String.class, groupBuy.getId()))
                .isEqualTo("미국");
    }

    @Test
    @DisplayName("(b)-1. 예전에 앞뒤 공백이 붙어 저장된 원산지도 country=일본, country= 일본 으로 찾는다")
    void filterIgnoresStoredSpaces() throws Exception {
        Product spaced = product("공백 저장 상품");
        GroupBuy groupBuy = saveGroupBuy(spaced, "일본");
        jdbcTemplate.update("update group_buy set origin_country = '  일본 ' where group_buy_id = ?", groupBuy.getId());
        Product clean = product("정상 저장 상품");
        saveGroupBuy(clean, "일본");

        for (String country : new String[]{"일본", " 일본  "}) {
            mockMvc.perform(get("/api/products").param("country", country))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(2))
                    .andExpect(jsonPath("$.data.content[*].productId").value(
                            containsInAnyOrder(spaced.getId().intValue(), clean.getId().intValue())));
        }
    }

    @Test
    @DisplayName("(b)-2. 대소문자만 다른 영문 원산지(Mexico)는 mexico·MEXICO로도 찾고, 부분 일치(Mex)는 0건")
    void filterIgnoresCase() throws Exception {
        Product upper = product("멕시코 LP");
        saveGroupBuy(upper, "Mexico");
        Product lower = product("멕시코 LP 2");
        saveGroupBuy(lower, "mexico");
        saveGroupBuy(product("다른 나라 LP"), "Japan");

        for (String country : new String[]{"Mexico", "mexico", "MEXICO"}) {
            mockMvc.perform(get("/api/products").param("country", country))
                    .andExpect(jsonPath("$.data.totalElements").value(2))
                    .andExpect(jsonPath("$.data.content[*].productId").value(
                            containsInAnyOrder(upper.getId().intValue(), lower.getId().intValue())));
        }
        mockMvc.perform(get("/api/products").param("country", "Mex"))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("(b)-3. 가운데 띄어쓰기가 다른 값은 다른 원산지 (미국·캐나다 ≠ 미국 · 캐나다)")
    void filterKeepsInnerSpaces() throws Exception {
        Product joined = product("붙여 쓴 상품");
        saveGroupBuy(joined, "미국·캐나다");
        saveGroupBuy(product("띄어 쓴 상품"), "미국 · 캐나다");

        mockMvc.perform(get("/api/products").param("country", "미국·캐나다"))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].productId").value(joined.getId().intValue()));
    }

    private Product product(String name) {
        return productRepository.save(Product.create(category, name, "설명", null, ItemCondition.NEW));
    }

    private GroupBuy saveGroupBuy(Product product, String originCountry) {
        LocalDateTime now = LocalDateTime.now(clock);
        return groupBuyRepository.save(GroupBuy.create(product, originCountry, 30000, 50000, 20000,
                ShippingFeeTiers.flat(5000), 10, 30, 3, now.minusDays(1), now.plusDays(7)));
    }

    private ResultActions createGroupBuy(Product product, String originCountry)
            throws Exception {
        LocalDateTime start = LocalDateTime.now(clock);
        Map<String, Object> body = new HashMap<>();
        body.put("productId", product.getId());
        body.put("originCountry", originCountry);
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
