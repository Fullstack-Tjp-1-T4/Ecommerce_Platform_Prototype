package com.shop.domain.external.autoimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.external.autoimport.AutoImportRunResult.Status;
import com.shop.domain.external.autoimport.AutoImportRunResult.StopReason;
import com.shop.domain.external.client.RequestRateLimiter;
import com.shop.domain.external.client.discogs.DiscogsProductClient;
import com.shop.domain.external.client.discogs.DiscogsProperties;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;

/**
 * 자동 가져오기 통합 테스트: 실제 가져오기·이미지 저장 서비스·H2까지 묶어서 확인한다.
 * Discogs는 MockRestServiceServer로 바꿔 끼운다 (실제 API 호출 없음, 토큰은 가짜 값).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.external-auto-import.enabled=true",
        "app.file.upload-dir=" + ExternalAutoImportIntegrationTest.UPLOAD_DIR})
class ExternalAutoImportIntegrationTest {

    static final String UPLOAD_DIR = "build/test-uploads-auto-import";
    private static final String BASE_URL = "https://api.discogs.test";
    private static final String IMAGE = "https://i.discogs.com/front.jpg";
    private static final String PRICE = "20.78";
    private static final Pattern RELEASE = Pattern.compile("/releases/(\\d+)$");
    private static final String PASSWORD = "password123";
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

    @Autowired ExternalAutoImportService autoImportService;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired CategoryRepository categoryRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    final AtomicInteger searchRequests = new AtomicInteger();
    final AtomicInteger detailRequests = new AtomicInteger();
    /** n번째 검색 요청(1부터)에 돌려줄 release ID 목록 */
    IntFunction<List<Integer>> searchIds = n -> List.of();
    HttpStatus searchStatus = HttpStatus.OK;

    @BeforeEach
    void setUp() {
        cleanUp();
        server.reset();
        server.expect(manyTimes(), requestTo(Matchers.startsWith(BASE_URL + "/database/search")))
                .andRespond(request -> {
                    int n = searchRequests.incrementAndGet();
                    if (searchStatus != HttpStatus.OK) {
                        return withStatus(searchStatus).createResponse(request);
                    }
                    return withSuccess(searchBody(searchIds.apply(n)), MediaType.APPLICATION_JSON)
                            .createResponse(request);
                });
        server.expect(manyTimes(), requestTo(Matchers.matchesPattern(".*/releases/\\d+")))
                .andRespond(request -> {
                    detailRequests.incrementAndGet();
                    Matcher m = RELEASE.matcher(request.getURI().getPath());
                    m.find();
                    return withSuccess(releaseBody(Integer.parseInt(m.group(1))), MediaType.APPLICATION_JSON)
                            .createResponse(request);
                });
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("첫 실행: 음반·미디어 카테고리를 만들고 5개를 저장한다. 커버 PNG가 썸네일이 되고, 공동구매는 만들지 않는다")
    void firstRun() throws Exception {
        searchIds = n -> IntStream.rangeClosed(1, 8).boxed().toList();

        AutoImportRunResult result = autoImportService.runOnce();

        assertThat(result.status()).isEqualTo(Status.COMPLETED);
        assertThat(result.created()).isEqualTo(5);
        assertThat(searchRequests.get()).isEqualTo(1);
        assertThat(detailRequests.get()).isLessThanOrEqualTo(5); // 상세는 10분 캐시라 앞 테스트에서 읽은 것은 다시 안 부른다

        Long categoryId = jdbcTemplate.queryForObject("select category_id from category where name = '음반·미디어'",
                Long.class);
        List<Map<String, Object>> products = jdbcTemplate.queryForList(
                "select * from product order by product_id");
        assertThat(products).hasSize(5);
        assertThat(products).allSatisfy(p -> {
            assertThat(p.get("category_id")).isEqualTo(categoryId);
            assertThat(p.get("external_source")).isEqualTo("discogs");
            assertThat((String) p.get("thumbnail_url")).startsWith("/uploads/products/").endsWith(".png");
            // Discogs 이미지·가격(Restricted Data)은 어디에도 없다
            assertThat(p.values()).allSatisfy(v -> assertThat(String.valueOf(v))
                    .doesNotContain("i.discogs.com").doesNotContain(PRICE));
        });
        assertThat(products).extracting(p -> p.get("external_id")).containsExactly("1", "2", "3", "4", "5");
        assertThat(products.get(0).get("name")).isEqualTo("Artist 1 - Album 1");
        assertThat(count("product_image")).isEqualTo(5);
        assertThat(count("external_auto_import")).isEqualTo(5);
        assertThat(jdbcTemplate.queryForList("select origin_country from external_auto_import", String.class))
                .hasSize(5).containsOnly("일본"); // Discogs "Japan" → 한글
        assertThat(count("group_buy")).isZero();

        // 저장된 커버 파일은 600×600 PNG
        String url = (String) products.get(0).get("thumbnail_url");
        Path file = Path.of(UPLOAD_DIR).resolve(url.substring("/uploads/".length()));
        assertThat(javax.imageio.ImageIO.read(file.toFile()).getWidth()).isEqualTo(600);
        assertThat(javax.imageio.ImageIO.read(file.toFile()).getHeight()).isEqualTo(600);
    }

    @Test
    @DisplayName("다시 실행해도(재시작 포함) 같은 외부 상품은 두 번 저장되지 않는다: 이미 가져온 것은 건너뛰고 새것만")
    void noDuplicates() {
        searchIds = n -> IntStream.rangeClosed(1, 8).boxed().toList();
        autoImportService.runOnce();

        AutoImportRunResult second = autoImportService.runOnce();

        assertThat(second.created()).isEqualTo(3); // 6, 7, 8만 남음
        assertThat(second.skipped().get("ALREADY_IMPORTED")).isGreaterThanOrEqualTo(5);
        assertThat(count("product")).isEqualTo(8);
        assertThat(jdbcTemplate.queryForObject(
                "select count(distinct external_id) from product where external_source = 'discogs'", Long.class))
                .isEqualTo(8);
        assertThat(count("external_auto_import")).isEqualTo(8);
    }

    @Test
    @DisplayName("관리자가 먼저 직접 가져온 상품은 자동으로 다시 가져오지 않고, 자동 표시도 붙이지 않는다")
    void skipsManuallyImported() throws Exception {
        Long categoryId = categoryRepository.save(com.shop.domain.category.entity.Category.create("음반·미디어")).getId();
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        String token = login("admin@test.com");
        mockMvc.perform(post("/api/admin/external-products/{id}/import", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + "}"))
                .andExpect(status().isCreated());
        searchIds = n -> List.of(1, 2);

        AutoImportRunResult result = autoImportService.runOnce();

        assertThat(result.created()).isEqualTo(1);
        assertThat(count("product")).isEqualTo(2);
        assertThat(jdbcTemplate.queryForList("select p.external_id from external_auto_import a"
                + " join product p on p.product_id = a.product_id", String.class)).containsExactly("2");
        assertThat(count("category")).isEqualTo(1); // 있는 음반·미디어 카테고리를 그대로 씀
    }

    @Test
    @DisplayName("검색에서 429가 오면 그 실행은 바로 멈추고 아무것도 저장하지 않는다")
    void stopsOn429() {
        searchStatus = HttpStatus.TOO_MANY_REQUESTS;

        AutoImportRunResult result = autoImportService.runOnce();

        assertThat(result.stopReason()).isEqualTo(StopReason.RATE_LIMITED);
        assertThat(searchRequests.get()).isEqualTo(1);
        assertThat(detailRequests.get()).isZero();
        assertThat(count("product")).isZero();
    }

    @Test
    @DisplayName("한 번 실행의 외부 호출은 15회까지: 검색 결과가 계속 비어도 15번 검색하고 멈춘다")
    void callLimit() {
        searchIds = n -> List.of();

        AutoImportRunResult result = autoImportService.runOnce();

        assertThat(result.stopReason()).isEqualTo(StopReason.CALL_LIMIT);
        assertThat(searchRequests.get() + detailRequests.get()).isEqualTo(15);
    }

    @Test
    @DisplayName("자동 가져온 상품이 상한(40개)이면 외부 API를 부르지 않는다")
    void totalCap() {
        searchIds = n -> IntStream.rangeClosed(1, 20).map(i -> i + n * 100).boxed().toList();
        for (int i = 0; i < 8; i++) {
            assertThat(autoImportService.runOnce().created()).isEqualTo(5);
        }
        int before = searchRequests.get() + detailRequests.get();

        AutoImportRunResult result = autoImportService.runOnce();

        assertThat(count("external_auto_import")).isEqualTo(40);
        assertThat(result.status()).isEqualTo(Status.NOTHING_TO_DO);
        assertThat(searchRequests.get() + detailRequests.get()).isEqualTo(before);
    }

    @Test
    @DisplayName("관리자 API로 자동 가져온 상품 목록을 최근 것부터 본다 (외부 API 호출 없음)")
    void listAutoImported() throws Exception {
        searchIds = n -> List.of(1, 2, 3);
        autoImportService.runOnce();
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        int requests = searchRequests.get() + detailRequests.get();

        mockMvc.perform(get("/api/admin/external-products/auto-imports")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login("admin@test.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(3))
                .andExpect(jsonPath("$.data.content[0].externalId").value("3"))
                .andExpect(jsonPath("$.data.content[0].name").value("Artist 3 - Album 3"))
                .andExpect(jsonPath("$.data.content[0].externalSource").value("discogs"))
                .andExpect(jsonPath("$.data.content[0].externalUrl").value("https://www.discogs.com/release/3"))
                .andExpect(jsonPath("$.data.content[0].originCountry").value("일본"))
                .andExpect(jsonPath("$.data.content[0].thumbnailUrl").value(Matchers.endsWith(".png")))
                .andExpect(jsonPath("$.data.content[0].importedAt").exists());
        assertThat(searchRequests.get() + detailRequests.get()).isEqualTo(requests);
    }

    // ---- helpers ----

    private static String searchBody(List<Integer> ids) {
        String items = ids.stream().map(id -> "{\"id\":" + id + ",\"title\":\"Artist " + id + " - Album " + id
                        + "\",\"country\":\"Japan\",\"cover_image\":\"" + IMAGE + "\",\"thumb\":\"\","
                        + "\"format\":[\"Vinyl\",\"LP\"],\"formats\":[{\"name\":\"Vinyl\"}],\"type\":\"release\"}")
                .collect(Collectors.joining(","));
        return "{\"pagination\":{\"page\":1,\"pages\":5,\"per_page\":20,\"items\":100},\"results\":[" + items + "]}";
    }

    private static String releaseBody(int id) {
        return """
                {"id":%d,"title":"Album %d","country":"Japan","year":1997,
                 "artists":[{"name":"Artist %d","join":""}],
                 "formats":[{"name":"Vinyl","qty":"1","descriptions":["LP"]}],
                 "images":[{"type":"primary","uri":"%s"}],
                 "labels":[{"name":"Label"}],
                 "lowest_price":%s,"num_for_sale":3,"estimated_weight":230,
                 "uri":"https://www.discogs.com/release/%d"}
                """.formatted(id, id, id, IMAGE, PRICE, id);
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    private long count(String table) {
        return jdbcTemplate.queryForObject("select count(*) from " + table, Long.class);
    }

    private void cleanUp() {
        jdbcTemplate.update("delete from external_auto_import");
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
        deleteUploads();
    }

    private static void deleteUploads() {
        Path root = Path.of(UPLOAD_DIR);
        if (!Files.exists(root)) {
            return;
        }
        try (var paths = Files.walk(root)) {
            paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
