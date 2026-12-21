package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.dto.OriginCountryResponse;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.product.service.ProductService;
import com.shop.support.MutableClock;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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

/** GET /api/products/origin-countries: 원산지별 상품 수 (상품의 가장 최근 공동구매 기준) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class OriginCountryListIntegrationTest {

    private static final String URL = "/api/products/origin-countries";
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
    ProductService productService;

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @Autowired
    MutableClock clock;

    Category category;
    int productSeq;

    @BeforeEach
    void setUp() {
        cleanUp();
        category = categoryRepository.save(Category.create("음반"));
    }

    @AfterEach
    void tearDown() {
        statistics().setStatisticsEnabled(false);
        cleanUp();
    }

    @Test
    @DisplayName("1. 공동구매가 하나도 없으면 200 빈 목록 (공동구매 없는 상품만 있어도)")
    void emptyWhenNoGroupBuy() throws Exception {
        product();

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @DisplayName("2. 상품의 가장 최근 공동구매 원산지로 센다: 예전 공동구매가 일본이고 최근이 미국이면 미국만")
    void countsByLatestGroupBuy() throws Exception {
        Product product = product();
        GroupBuy old = saveGroupBuy(product, "일본");
        jdbcTemplate.update("update group_buy set status = 'FAILED' where group_buy_id = ?", old.getId());
        saveGroupBuy(product, "미국");

        assertThat(originCountries()).containsExactly(Map.entry("미국", 1L));
    }

    @Test
    @DisplayName("3. 공동구매 없는 상품은 세지 않는다")
    void productWithoutGroupBuyExcluded() throws Exception {
        product();
        product();
        saveGroupBuy(product(), "일본");

        assertThat(originCountries()).containsExactly(Map.entry("일본", 1L));
    }

    @Test
    @DisplayName("4. 공동구매 상태를 따지지 않는다: 모집 중·성공·실패·마감 지난 모집 중 모두 센다")
    void allStatusesCounted() throws Exception {
        saveGroupBuy(product(), "일본");
        GroupBuy success = saveGroupBuy(product(), "일본");
        jdbcTemplate.update("update group_buy set status = 'SUCCESS' where group_buy_id = ?", success.getId());
        GroupBuy failed = saveGroupBuy(product(), "일본");
        jdbcTemplate.update("update group_buy set status = 'FAILED' where group_buy_id = ?", failed.getId());
        GroupBuy expired = saveGroupBuy(product(), "일본");
        jdbcTemplate.update("update group_buy set end_at = ? where group_buy_id = ?",
                LocalDateTime.now(clock).minusDays(1), expired.getId());

        assertThat(originCountries()).containsExactly(Map.entry("일본", 4L));
    }

    @Test
    @DisplayName("5. 이름 가나다순 (한국어 Collator): 영문이 한글보다 앞, 영문끼리는 대소문자 구분 없이 알파벳순")
    void sortedByKoreanCollator() throws Exception {
        for (String country : List.of("해외", "미국", "Mexico", "일본", "brazil", "전 세계", "USA")) {
            saveGroupBuy(product(), country);
        }

        assertThat(originCountries().keySet())
                .containsExactly("brazil", "Mexico", "USA", "미국", "일본", "전 세계", "해외");
    }

    @Test
    @DisplayName("6. 앞뒤 공백·대소문자만 다른 값은 합치고 상품 수를 더함, 이름은 많이 쓰인 표기, 공백뿐인 값은 뺀다")
    void mergesSpacesAndCase() throws Exception {
        saveGroupBuy(product(), "일본");
        saveGroupBuy(product(), "일본");
        storedAs(saveGroupBuy(product(), "일본"), " 일본  ");
        saveGroupBuy(product(), "Mexico");
        saveGroupBuy(product(), "Mexico");
        saveGroupBuy(product(), "mexico");
        storedAs(saveGroupBuy(product(), "임시"), "   ");

        assertThat(originCountries()).containsExactly(Map.entry("Mexico", 3L), Map.entry("일본", 3L));
    }

    @Test
    @DisplayName("7. 가운데 띄어쓰기가 다른 값은 합치지 않는다 (미국·캐나다 / 미국 · 캐나다, Collator가 띄어쓰기를 거의 무시해 붙여 쓴 쪽이 앞)")
    void innerSpacesNotMerged() throws Exception {
        saveGroupBuy(product(), "미국·캐나다");
        saveGroupBuy(product(), "미국·캐나다");
        saveGroupBuy(product(), "미국 · 캐나다");

        assertThat(originCountries())
                .containsExactly(Map.entry("미국·캐나다", 2L), Map.entry("미국 · 캐나다", 1L));
    }

    @Test
    @DisplayName("8. 목록의 productCount = GET /api/products?country={name}의 totalElements (모든 항목), 합계 = 공동구매 있는 상품 수")
    void productCountMatchesCountryFilter() throws Exception {
        // 예전 공동구매와 대표 공동구매의 원산지가 다른 상품
        Product moved = product();
        GroupBuy movedOld = saveGroupBuy(moved, "영국");
        jdbcTemplate.update("update group_buy set status = 'FAILED' where group_buy_id = ?", movedOld.getId());
        saveGroupBuy(moved, "일본");
        // 앞뒤 공백·대소문자 다른 표기, 여러 상태, 가운데 띄어쓰기 다른 값, 공동구매 없는 상품, 공백뿐인 값
        saveGroupBuy(product(), "일본");
        storedAs(saveGroupBuy(product(), "일본"), "일본 ");
        GroupBuy success = saveGroupBuy(product(), "미국");
        jdbcTemplate.update("update group_buy set status = 'SUCCESS' where group_buy_id = ?", success.getId());
        GroupBuy expired = saveGroupBuy(product(), "미국");
        jdbcTemplate.update("update group_buy set end_at = ? where group_buy_id = ?",
                LocalDateTime.now(clock).minusDays(1), expired.getId());
        saveGroupBuy(product(), "Mexico");
        saveGroupBuy(product(), "Mexico");
        storedAs(saveGroupBuy(product(), "mexico"), "  mexico");
        saveGroupBuy(product(), "미국·캐나다");
        saveGroupBuy(product(), "미국 · 캐나다");
        saveGroupBuy(product(), "해외");
        storedAs(saveGroupBuy(product(), "임시"), " ");
        product();

        Map<String, Long> countries = originCountries();
        assertThat(countries.keySet())
                .containsExactly("Mexico", "미국", "미국·캐나다", "미국 · 캐나다", "일본", "해외");
        for (Map.Entry<String, Long> entry : countries.entrySet()) {
            JsonNode page = data(mockMvc.perform(get("/api/products")
                    .param("country", entry.getKey()).param("size", "100")));
            assertThat(page.get("totalElements").asLong()).as("?country=" + entry.getKey())
                    .isEqualTo(entry.getValue());
            assertThat(page.get("content")).as("?country=" + entry.getKey()).hasSize(entry.getValue().intValue());
        }
        assertThat(countries.values().stream().mapToLong(Long::longValue).sum())
                .as("공백뿐인 원산지·공동구매 없는 상품을 뺀 상품 수").isEqualTo(11);
        assertThat(countries).containsEntry("일본", 3L).containsEntry("Mexico", 3L).containsEntry("미국", 2L)
                .doesNotContainKey("영국");
    }

    @Test
    @DisplayName("9. 공개 API: 로그인 없이 200, 일반 회원 토큰으로도 200 (같은 결과)")
    void publicApi() throws Exception {
        saveGroupBuy(product(), "일본");
        memberRepository.save(Member.createUser("user@test.com", passwordEncoder.encode(PASSWORD),
                "홍길동", "구매자", "010-1234-5678"));
        String userToken = login("user@test.com");

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("일본"))
                .andExpect(jsonPath("$.data[0].productCount").value(1));
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("일본"))
                .andExpect(jsonPath("$.data[0].productCount").value(1));
    }

    @Test
    @DisplayName("10. SQL 1번: 상품 30개·원산지 3개(예전 공동구매 포함)여도 쿼리 1번, 엔티티를 따로 불러오지 않음")
    void singleQuery() {
        List<String> countries = List.of("일본", "미국", "영국");
        for (int i = 0; i < 30; i++) {
            Product product = product();
            if (i % 2 == 0) {
                GroupBuy old = saveGroupBuy(product, "해외");
                jdbcTemplate.update("update group_buy set status = 'FAILED' where group_buy_id = ?", old.getId());
            }
            saveGroupBuy(product, countries.get(i % 3));
        }
        Statistics statistics = statistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        List<OriginCountryResponse> result = productService.getOriginCountries();

        assertThat(result).extracting(OriginCountryResponse::name).containsExactly("미국", "영국", "일본");
        assertThat(result).extracting(OriginCountryResponse::productCount).containsExactly(10L, 10L, 10L);
        assertThat(statistics.getPrepareStatementCount()).as("SQL 수").isEqualTo(1);
        assertThat(statistics.getEntityFetchCount()).isZero();
    }

    // ---- 도우미 ----

    /** 응답을 순서 그대로 이름 → 상품 수로 */
    private Map<String, Long> originCountries() throws Exception {
        JsonNode data = data(mockMvc.perform(get(URL)).andExpect(status().isOk()));
        Map<String, Long> result = new LinkedHashMap<>();
        List<String> names = new ArrayList<>();
        for (JsonNode item : data) {
            names.add(item.get("name").asText());
            result.put(item.get("name").asText(), item.get("productCount").asLong());
        }
        assertThat(names).as("이름 중복 없음").doesNotHaveDuplicates();
        return result;
    }

    private JsonNode data(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("data");
    }

    private Product product() {
        return productRepository.save(Product.create(category, "상품 " + (++productSeq), "설명", null,
                ItemCondition.NEW));
    }

    private GroupBuy saveGroupBuy(Product product, String originCountry) {
        LocalDateTime now = LocalDateTime.now(clock);
        return groupBuyRepository.save(GroupBuy.create(product, originCountry, 30000, 50000, 20000,
                ShippingFeeTiers.flat(5000), 10, 30, 3, now.minusDays(1), now.plusDays(7)));
    }

    /** 등록 때 공백을 지우기 전에 들어간 예전 데이터처럼, DB 값을 그대로 바꾼다 */
    private void storedAs(GroupBuy groupBuy, String rawOriginCountry) {
        jdbcTemplate.update("update group_buy set origin_country = ? where group_buy_id = ?",
                rawOriginCountry, groupBuy.getId());
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    private Statistics statistics() {
        return entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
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
