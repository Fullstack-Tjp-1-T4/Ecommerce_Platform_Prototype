package com.shop.domain.external;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.external.client.RequestRateLimiter;
import com.shop.domain.external.client.discogs.DiscogsProductClient;
import com.shop.domain.external.client.discogs.DiscogsProperties;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.RestClient;

/**
 * 외부 상품 가져오기 (POST /api/admin/external-products/{externalId}/import) 통합 테스트.
 * Discogs 클라이언트는 MockRestServiceServer에 묶은 것으로 바꿔 끼운다. (실제 API는 부르지 않음, 토큰은 가짜 값)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ExternalProductImportIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final String BASE_URL = "https://api.discogs.test";
    private static final String PRICE = "20.78";
    private static final String IMAGE = "https://i.discogs.com/front.jpg";
    private static MockRestServiceServer server;

    @TestBean(name = "discogsProductClient")
    DiscogsProductClient discogsProductClient;

    static DiscogsProductClient discogsProductClient() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        DiscogsProperties properties = new DiscogsProperties("dummy-test-token", BASE_URL, "Team4GroupBuy/1.0",
                Duration.ofSeconds(3), Duration.ofSeconds(5), 20, 1000);
        return new DiscogsProductClient(builder, properties,
                new RequestRateLimiter(1000, Duration.ofMinutes(1), Clock.systemUTC()));
    }

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired MemberRepository memberRepository;
    @Autowired CategoryRepository categoryRepository;

    String adminToken;
    String userToken;
    Long musicCategoryId;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        server.reset();
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        memberRepository.save(Member.createUser("user@test.com", passwordEncoder.encode(PASSWORD),
                "홍길동", "구매자", "010-1234-5678"));
        adminToken = login("admin@test.com");
        userToken = login("user@test.com");
        musicCategoryId = categoryRepository.save(Category.create("음반·미디어")).getId();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("가져오기 성공: 201 + productId·이름·한글 원산지. 저장은 이름·자동 설명·출처 3개뿐, 썸네일·이미지·가격은 저장하지 않는다")
    void importSuccess() throws Exception {
        expectRelease(1001, "Cage (2)", "Radiohead", "US");

        JsonNode data = importProduct("1001", Map.of("categoryId", musicCategoryId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Cage - Radiohead"))
                .andExpect(jsonPath("$.data.originCountry").value("미국"))
                .andExpect(jsonPath("$.data.externalSource").value("discogs"))
                .andExpect(jsonPath("$.data.externalId").value("1001"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)
                .transform(this::data);
        long productId = data.get("productId").asLong();

        Map<String, Object> row = jdbcTemplate.queryForMap("select * from product where product_id = ?", productId);
        assertThat(row.get("name")).isEqualTo("Cage - Radiohead");
        assertThat(row.get("description")).isEqualTo("Vinyl, LP, Limited Edition / Fondle 'Em Records / 1997");
        assertThat(row.get("item_condition")).isEqualTo("NEW");
        assertThat(row.get("category_id")).isEqualTo(musicCategoryId);
        assertThat(row.get("external_source")).isEqualTo("discogs");
        assertThat(row.get("external_id")).isEqualTo("1001");
        assertThat(row.get("external_url")).isEqualTo("https://www.discogs.com/release/1001-Cage-Radiohead");
        assertThat(row.get("thumbnail_url")).isNull();
        // 공동구매 가격 계산용 형식 정보 (Vinyl 1장, Limited Edition)
        assertThat(row.get("media_format")).isEqualTo("VINYL");
        assertThat(row.get("media_quantity")).isEqualTo(1);
        assertThat(row.get("is_limited")).isEqualTo(true);
        assertThat(row.get("is_box_set")).isEqualTo(false);
        // 이미지·가격(Restricted Data)이 어느 컬럼에도 없다
        assertThat(row.values()).allSatisfy(v -> assertThat(String.valueOf(v))
                .doesNotContain(PRICE).doesNotContain("i.discogs.com"));
        assertThat(count("product_image")).isZero();

        // 상품 상세: 출처 링크용 externalSource·externalUrl, 이미지 없음
        mockMvc.perform(get("/api/products/{id}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.externalSource").value("discogs"))
                .andExpect(jsonPath("$.data.externalUrl").value("https://www.discogs.com/release/1001-Cage-Radiohead"))
                .andExpect(jsonPath("$.data.thumbnailUrl").doesNotExist())
                .andExpect(jsonPath("$.data.images").isEmpty());
        server.verify();
    }

    @Test
    @DisplayName("설명을 보내면 그대로, 상태 USED도 반영. 요청에 이름을 끼워 보내도 서버가 외부 상세의 이름을 쓴다")
    void importWithDescription() throws Exception {
        expectRelease(1002, "Radiohead", "OK Computer", "UK");

        importProduct("1002", Map.of("categoryId", musicCategoryId, "itemCondition", "USED",
                "description", "  초판 LP, 상태 좋음  ", "name", "가짜 이름"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Radiohead - OK Computer"))
                .andExpect(jsonPath("$.data.originCountry").value("영국"));

        Map<String, Object> row = jdbcTemplate.queryForMap("select * from product where external_id = '1002'");
        assertThat(row.get("description")).isEqualTo("초판 LP, 상태 좋음");
        assertThat(row.get("item_condition")).isEqualTo("USED");
        assertThat(row.get("name")).isEqualTo("Radiohead - OK Computer");
    }

    @Test
    @DisplayName("같은 외부 상품을 또 가져오면 409 EXTERNAL_005 + 기존 productId (Discogs는 다시 부르지 않음)")
    void duplicate() throws Exception {
        expectRelease(1003, "A", "B", "Japan");
        long productId = importProduct("1003", Map.of("categoryId", musicCategoryId))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)
                .transform(this::data).get("productId").asLong();

        importProduct("1003", Map.of("categoryId", musicCategoryId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("EXTERNAL_005"))
                .andExpect(jsonPath("$.message").value("이미 가져온 외부 상품입니다."))
                .andExpect(jsonPath("$.data.productId").value(productId));
        assertThat(count("product")).isEqualTo(1);
        server.verify(); // /releases/1003 은 한 번만
    }

    @Test
    @DisplayName("미리보기 목록·상세에 이미 가져온 상품인지(imported, productId) 표시")
    void previewShowsImported() throws Exception {
        // MockRestServiceServer는 요청이 나간 뒤 기대값을 추가할 수 없어서 미리 등록한다
        server.expect(once(), requestTo(Matchers.startsWith(BASE_URL + "/database/search")))
                .andRespond(withSuccess("""
                        {"pagination":{"page":1,"pages":1,"per_page":20,"items":2},
                         "results":[
                          {"id":1004,"title":"A - Imported","country":"US","cover_image":"%s",
                           "format":["Vinyl"],"formats":[{"name":"Vinyl"}]},
                          {"id":1005,"title":"A - New","country":"US","cover_image":"%s",
                           "format":["Vinyl"],"formats":[{"name":"Vinyl"}]}]}
                        """.formatted(IMAGE, IMAGE), MediaType.APPLICATION_JSON));
        expectRelease(1004, "A", "Imported", "US");
        long productId = importProduct("1004", Map.of("categoryId", musicCategoryId))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)
                .transform(this::data).get("productId").asLong();

        mockMvc.perform(get("/api/admin/external-products").param("keyword", "a")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].imported").value(true))
                .andExpect(jsonPath("$.data.content[0].productId").value(productId))
                .andExpect(jsonPath("$.data.content[1].imported").value(false))
                .andExpect(jsonPath("$.data.content[1].productId").doesNotExist());
        // 상세는 캐시(10분)에서 읽고 가져오기 여부를 붙인다
        mockMvc.perform(get("/api/admin/external-products/1004")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imported").value(true))
                .andExpect(jsonPath("$.data.productId").value(productId));
        server.verify();
    }

    @Test
    @DisplayName("없는 externalId: Discogs 404 → 404 EXTERNAL_001, 상품을 만들지 않는다")
    void notFound() throws Exception {
        server.expect(once(), requestTo(BASE_URL + "/releases/999999"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        importProduct("999999", Map.of("categoryId", musicCategoryId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EXTERNAL_001"));
        assertThat(count("product")).isZero();
    }

    @Test
    @DisplayName("카테고리 없음: 없는 ID는 404 CATEGORY_001, 비우면 400 COMMON_001. 둘 다 Discogs를 부르지 않는다")
    void categoryMissing() throws Exception {
        server.expect(never(), requestTo(Matchers.startsWith(BASE_URL)));

        importProduct("1006", Map.of("categoryId", 987654))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_001"));
        importProduct("1006", Map.of("itemCondition", "NEW"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        assertThat(count("product")).isZero();
        server.verify();
    }

    @Test
    @DisplayName("일반 회원은 403 AUTH_004, 로그인 안 하면 401")
    void forbidden() throws Exception {
        mockMvc.perform(post("/api/admin/external-products/1001/import")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("categoryId", musicCategoryId))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        mockMvc.perform(post("/api/admin/external-products/1001/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("categoryId", musicCategoryId))))
                .andExpect(status().isUnauthorized());
        assertThat(count("product")).isZero();
    }

    @Test
    @DisplayName("직접 등록한 상품은 외부 출처가 모두 null이고, 여러 개여도 유니크 제약에 걸리지 않는다")
    void directProductsUnaffected() throws Exception {
        for (String name : new String[] {"직접 등록 1", "직접 등록 2"}) {
            mockMvc.perform(post("/api/admin/products")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("categoryId", musicCategoryId,
                                    "name", name, "itemCondition", "NEW"))))
                    .andExpect(status().isCreated());
        }
        assertThat(jdbcTemplate.queryForObject("select count(*) from product where external_source is null"
                + " and external_id is null and external_url is null", Long.class)).isEqualTo(2L);
        Long id = jdbcTemplate.queryForObject("select min(product_id) from product", Long.class);
        mockMvc.perform(get("/api/products/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.externalSource").doesNotExist())
                .andExpect(jsonPath("$.data.externalUrl").doesNotExist());
    }

    // ---------------- 도우미 ----------------

    /** Discogs 상세 응답: 이미지·가격·매물 수가 들어 있지만 저장되면 안 된다 */
    private void expectRelease(long id, String artist, String title, String country) {
        server.expect(once(), requestTo(BASE_URL + "/releases/" + id))
                .andRespond(withSuccess("""
                        {"id":%d,"title":"%s","country":"%s","year":1997,
                         "artists":[{"name":"%s","join":""}],
                         "formats":[{"name":"Vinyl","qty":"1","descriptions":["LP","Limited Edition"]}],
                         "images":[{"type":"primary","uri":"%s"}],
                         "labels":[{"name":"Fondle 'Em Records"}],
                         "lowest_price":%s,"num_for_sale":17,"estimated_weight":230,
                         "uri":"https://www.discogs.com/release/%d-%s"}
                        """.formatted(id, title, country, artist, IMAGE, PRICE, id,
                        (artist.replace(" (2)", "") + "-" + title).replace(' ', '-')), MediaType.APPLICATION_JSON));
    }

    private ResultActions importProduct(String externalId, Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/admin/external-products/{id}/import", externalId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode data(String body) {
        try {
            return objectMapper.readTree(body).get("data");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private long count(String table) {
        return jdbcTemplate.queryForObject("select count(*) from " + table, Long.class);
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
        jdbcTemplate.update("delete from group_buy");
        jdbcTemplate.update("delete from product");
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
