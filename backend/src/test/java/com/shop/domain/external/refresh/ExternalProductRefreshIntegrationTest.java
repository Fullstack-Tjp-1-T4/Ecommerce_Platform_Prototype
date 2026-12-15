package com.shop.domain.external.refresh;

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
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.external.client.RequestRateLimiter;
import com.shop.domain.external.client.discogs.DiscogsProductClient;
import com.shop.domain.external.client.discogs.DiscogsProperties;
import com.shop.domain.external.dto.ExternalProductImportRequest;
import com.shop.domain.external.refresh.RefreshRunResult.StopReason;
import com.shop.domain.external.service.ExternalProductImportService;
import com.shop.domain.groupbuy.dto.GroupBuyCreateRequest;
import com.shop.domain.groupbuy.service.GroupBuyService;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
 * 외부 상품 6시간 갱신 통합 테스트: 실제 가져오기·상품 수정·공동구매 서비스와 H2까지 묶어서 확인한다.
 * Discogs는 MockRestServiceServer로 바꿔 끼운다 (실제 API 호출 없음, 토큰은 가짜 값).
 * 상세 캐시(10분)가 테스트끼리 섞이지 않게 테스트마다 다른 외부 ID 범위를 쓴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.external-product-refresh.enabled=true")
class ExternalProductRefreshIntegrationTest {

    private static final String BASE_URL = "https://api.discogs.test";
    private static final Pattern RELEASE = Pattern.compile("/releases/(\\d+)$");
    private static final String PASSWORD = "password123";
    private static final AtomicInteger NEXT_BASE = new AtomicInteger(10_000);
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

    @Autowired ExternalProductRefreshService refreshService;
    @Autowired ExternalProductImportService importService;
    @Autowired GroupBuyService groupBuyService;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired CategoryRepository categoryRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired Clock clock;

    /** 외부 ID → 응답 (없으면 기본 release) */
    final Map<Integer, Release> releases = new ConcurrentHashMap<>();
    final AtomicInteger detailRequests = new AtomicInteger();
    int base;
    Long categoryId;

    record Release(String artist, String title, String label, String country, boolean image, HttpStatus status) {
        static Release of(int id) {
            return new Release("Artist " + id, "Album " + id, "Label", "Japan", true, HttpStatus.OK);
        }

        Release withTitle(String newTitle) {
            return new Release(artist, newTitle, label, country, image, status);
        }

        Release withLabel(String newLabel) {
            return new Release(artist, title, newLabel, country, image, status);
        }

        Release withStatus(HttpStatus newStatus) {
            return new Release(artist, title, label, country, image, newStatus);
        }

        Release withoutImage() {
            return new Release(artist, title, label, country, false, status);
        }
    }

    @BeforeEach
    void setUp() {
        cleanUp();
        base = NEXT_BASE.getAndAdd(100);
        server.reset();
        server.expect(manyTimes(), requestTo(Matchers.matchesPattern(".*/releases/\\d+")))
                .andRespond(request -> {
                    detailRequests.incrementAndGet();
                    Matcher m = RELEASE.matcher(request.getURI().getPath());
                    m.find();
                    int id = Integer.parseInt(m.group(1));
                    Release r = releases.getOrDefault(id, Release.of(id));
                    if (r.status() != HttpStatus.OK) {
                        return withStatus(r.status()).createResponse(request);
                    }
                    return withSuccess(body(id, r), MediaType.APPLICATION_JSON).createResponse(request);
                });
        categoryId = categoryRepository.save(Category.create("음반·미디어")).getId();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("가져오면 갱신 대상에 등록되고(마지막 갱신 = 지금) 5시간이 지나기 전에는 다시 읽지 않는다")
    void importRegistersSync() {
        long productId = importProduct(1, null);

        Map<String, Object> sync = syncRow(productId);
        assertThat(sync.get("status")).isEqualTo("ACTIVE");
        assertThat(sync.get("last_checked_at")).isNotNull();
        assertThat(sync.get("synced_name")).isEqualTo("Artist " + (base + 1) + " - Album " + (base + 1));
        assertThat(sync.get("synced_description")).isEqualTo("Vinyl, LP / Label / 1997");
        int before = detailRequests.get();

        RefreshRunResult result = refreshService.runOnce();

        assertThat(result.checked()).isZero();
        assertThat(detailRequests.get()).isEqualTo(before);
    }

    @Test
    @DisplayName("관리자가 설명을 직접 쓰고 가져오면 설명은 갱신 대상이 아니다 (synced_description = null)")
    void manualDescriptionNotManaged() {
        long productId = importProduct(1, "직접 쓴 설명");
        makeDue(productId);
        releases.put(base + 1, Release.of(base + 1).withLabel("New Label"));

        refreshService.runOnce();

        assertThat(product(productId).get("description")).isEqualTo("직접 쓴 설명");
        assertThat(syncRow(productId).get("synced_description")).isNull();
    }

    @Test
    @DisplayName("한 번에 10개·호출 10회까지, 오래된 것부터. 그대로인 상품은 시각만, 바뀐 상품은 이름·설명을 바꾼다")
    void refreshesOldestTenAndAppliesChanges() {
        List<Long> ids = new java.util.ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            ids.add(importProduct(i, null));
        }
        for (int i = 0; i < 12; i++) {
            setLastChecked(ids.get(i), now().minusHours(20 - i)); // 앞쪽이 더 오래됨
        }
        releases.put(base + 1, Release.of(base + 1).withTitle("Album Remastered").withLabel("New Label"));
        Object updatedAtBefore = product(ids.get(1)).get("updated_at");
        int before = detailRequests.get();

        RefreshRunResult result = refreshService.runOnce();

        assertThat(detailRequests.get() - before).isEqualTo(10);
        assertThat(result.calls()).isEqualTo(10);
        assertThat(result.checked()).isEqualTo(10);
        assertThat(result.changed()).isEqualTo(1);
        Map<String, Object> changed = product(ids.get(0));
        assertThat(changed.get("name")).isEqualTo("Artist " + (base + 1) + " - Album Remastered");
        assertThat(changed.get("description")).isEqualTo("Vinyl, LP / New Label / 1997");
        assertThat(syncRow(ids.get(0)).get("last_changed_at")).isNotNull();
        // 그대로인 상품: 상품은 안 바뀌고 갱신 시각만
        assertThat(product(ids.get(1)).get("updated_at")).isEqualTo(updatedAtBefore);
        assertThat(syncRow(ids.get(1)).get("last_changed_at")).isNull();
        assertThat(((java.sql.Timestamp) syncRow(ids.get(1)).get("last_checked_at")).toLocalDateTime())
                .isAfter(now().minusMinutes(1));
        // 가장 최근 2개는 다음 실행 차례, 6시간 넘었으므로 경고 수에 잡힘
        assertThat(((java.sql.Timestamp) syncRow(ids.get(11)).get("last_checked_at")).toLocalDateTime())
                .isBefore(now().minusHours(6));
        assertThat(result.staleCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("관리자가 고친 이름은 외부 이름이 바뀌어도 덮어쓰지 않는다")
    void keepsAdminEditedName() {
        long productId = importProduct(1, null);
        jdbcTemplate.update("update product set name = '관리자 이름' where product_id = ?", productId);
        makeDue(productId);
        releases.put(base + 1, Release.of(base + 1).withTitle("Changed"));

        RefreshRunResult result = refreshService.runOnce();

        assertThat(product(productId).get("name")).isEqualTo("관리자 이름");
        assertThat(result.skipped()).containsEntry("NAME_EDITED_BY_ADMIN", 1);
    }

    @Test
    @DisplayName("기존 외부 상품(이 기능 전에 가져옴)은 갱신 줄을 만들어 가장 먼저 갱신한다")
    void backfillsExistingProducts() {
        long productId = importProduct(1, null);
        jdbcTemplate.update("delete from external_product_sync");
        releases.put(base + 1, Release.of(base + 1).withTitle("New Title"));

        RefreshRunResult result = refreshService.runOnce();

        assertThat(result.backfilled()).isEqualTo(1);
        assertThat(result.checked()).isEqualTo(1);
        assertThat(product(productId).get("name")).isEqualTo("Artist " + (base + 1) + " - New Title");
        assertThat(syncRow(productId).get("synced_description")).isEqualTo("Vinyl, LP / Label / 1997");
    }

    @Test
    @DisplayName("이미지가 없어지는 등 미리보기 대상에서 빠져도 404가 아니면 판매 중단하지 않고 갱신한다")
    void previewFilterIsNotGone() {
        long productId = importProduct(1, null);
        makeDue(productId);
        releases.put(base + 1, Release.of(base + 1).withoutImage().withTitle("Still Here"));

        refreshService.runOnce();

        assertThat(syncRow(productId).get("status")).isEqualTo("ACTIVE");
        assertThat(product(productId).get("is_discontinued")).isEqualTo(false);
        assertThat(product(productId).get("name")).isEqualTo("Artist " + (base + 1) + " - Still Here");
    }

    @Test
    @DisplayName("실제 404 1번은 그대로 두고, 2번 연속이면 GONE + 판매 중단 + OPEN 공동구매 FAILED. 목록 API에 보인다(OPEN 0개)")
    void goneAfterTwoNotFound() throws Exception {
        long productId = importProduct(1, null);
        Long groupBuyId = openGroupBuy(productId);
        makeDue(productId);
        releases.put(base + 1, Release.of(base + 1).withStatus(HttpStatus.NOT_FOUND));

        RefreshRunResult first = refreshService.runOnce();

        assertThat(first.notFound()).isEqualTo(1);
        assertThat(syncRow(productId).get("status")).isEqualTo("ACTIVE");
        assertThat(syncRow(productId).get("not_found_count")).isEqualTo(1);
        assertThat(product(productId).get("is_discontinued")).isEqualTo(false);
        assertThat(jdbcTemplate.queryForObject("select status from group_buy where group_buy_id = ?", String.class,
                groupBuyId)).isEqualTo("OPEN"); // 1번이면 아무것도 안 함

        RefreshRunResult second = refreshService.runOnce(); // 갱신 시각이 안 바뀌었으므로 다시 차례

        assertThat(second.gone()).isEqualTo(1);
        assertThat(syncRow(productId).get("status")).isEqualTo("GONE");
        assertThat(syncRow(productId).get("gone_at")).isNotNull();
        assertThat(product(productId).get("is_discontinued")).isEqualTo(true);
        assertThat(jdbcTemplate.queryForObject("select status from group_buy where group_buy_id = ?", String.class,
                groupBuyId)).isEqualTo("FAILED");

        // GONE은 더 이상 갱신하지 않는다
        int before = detailRequests.get();
        refreshService.runOnce();
        assertThat(detailRequests.get()).isEqualTo(before);

        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        mockMvc.perform(get("/api/admin/external-products/gone")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login("admin@test.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].productId").value(productId))
                .andExpect(jsonPath("$.data.content[0].externalId").value(String.valueOf(base + 1)))
                .andExpect(jsonPath("$.data.content[0].discontinued").value(true))
                .andExpect(jsonPath("$.data.content[0].openGroupBuyCount").value(0))
                .andExpect(jsonPath("$.data.content[0].goneAt").exists());
    }

    @Test
    @DisplayName("404 다음에 성공하면 연속 수를 0으로 되돌린다")
    void notFoundCountResetsOnSuccess() {
        long productId = importProduct(1, null);
        makeDue(productId);
        releases.put(base + 1, Release.of(base + 1).withStatus(HttpStatus.NOT_FOUND));
        refreshService.runOnce();
        releases.remove(base + 1);

        refreshService.runOnce();

        assertThat(syncRow(productId).get("not_found_count")).isEqualTo(0);
        assertThat(syncRow(productId).get("status")).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("429면 그 실행은 바로 멈춘다 (호출 1번)")
    void stopsOn429() {
        long a = importProduct(1, null);
        long b = importProduct(2, null);
        makeDue(a);
        makeDue(b);
        releases.put(base + 1, Release.of(base + 1).withStatus(HttpStatus.TOO_MANY_REQUESTS));
        releases.put(base + 2, Release.of(base + 2).withStatus(HttpStatus.TOO_MANY_REQUESTS));
        int before = detailRequests.get();

        RefreshRunResult result = refreshService.runOnce();

        assertThat(result.stopReason()).isEqualTo(StopReason.RATE_LIMITED);
        assertThat(detailRequests.get() - before).isEqualTo(1);
    }

    @Test
    @DisplayName("5xx는 그 상품만 건너뛰고(fail_count +1, 갱신 시각 그대로) 다음 상품은 계속한다")
    void serverErrorSkipsOnlyThatProduct() {
        long a = importProduct(1, null);
        long b = importProduct(2, null);
        setLastChecked(a, now().minusHours(10));
        setLastChecked(b, now().minusHours(9));
        releases.put(base + 1, Release.of(base + 1).withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        Object checkedBefore = syncRow(a).get("last_checked_at");

        RefreshRunResult result = refreshService.runOnce();

        assertThat(result.skipped()).containsEntry("EXTERNAL_003", 1);
        assertThat(result.checked()).isEqualTo(1);
        assertThat(syncRow(a).get("fail_count")).isEqualTo(1);
        assertThat(syncRow(a).get("last_checked_at")).isEqualTo(checkedBefore);
        assertThat(((java.sql.Timestamp) syncRow(b).get("last_checked_at")).toLocalDateTime())
                .isAfter(now().minusMinutes(1));
    }

    @Test
    @DisplayName("자동 가져온 상품의 국가가 바뀌면 external_auto_import.origin_country도 바꾼다")
    void updatesAutoImportOriginCountry() {
        long productId = importProduct(1, null);
        jdbcTemplate.update("insert into external_auto_import (product_id, external_source, external_id, origin_country,"
                + " created_at) values (?, 'discogs', ?, '일본', now())", productId, String.valueOf(base + 1));
        makeDue(productId);
        releases.put(base + 1, new Release("Artist " + (base + 1), "Album " + (base + 1), "Label", "US", true,
                HttpStatus.OK));

        refreshService.runOnce();

        assertThat(jdbcTemplate.queryForObject("select origin_country from external_auto_import where product_id = ?",
                String.class, productId)).isEqualTo("미국");
    }

    // ---- helpers ----

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private long importProduct(int offset, String description) {
        return importService.importProduct(String.valueOf(base + offset),
                new ExternalProductImportRequest(categoryId, ItemCondition.NEW, description)).productId();
    }

    private Long openGroupBuy(long productId) {
        LocalDateTime now = now();
        return groupBuyService.createGroupBuy(new GroupBuyCreateRequest(productId, "일본", 45000, 120000, 25000,
                15000, 10000, 6000, 10, 30, 3, now, now.plusDays(14)));
    }

    private void makeDue(long productId) {
        setLastChecked(productId, now().minusHours(6));
    }

    private void setLastChecked(long productId, LocalDateTime at) {
        jdbcTemplate.update("update external_product_sync set last_checked_at = ? where product_id = ?", at,
                productId);
    }

    private Map<String, Object> syncRow(long productId) {
        return jdbcTemplate.queryForMap("select * from external_product_sync where product_id = ?", productId);
    }

    private Map<String, Object> product(long productId) {
        return jdbcTemplate.queryForMap("select * from product where product_id = ?", productId);
    }

    private static String body(int id, Release r) {
        String images = r.image() ? "[{\"type\":\"primary\",\"uri\":\"https://i.discogs.com/" + id + ".jpg\"}]" : "[]";
        return """
                {"id":%d,"title":"%s","country":"%s","year":1997,
                 "artists":[{"name":"%s","join":""}],
                 "formats":[{"name":"Vinyl","qty":"1","descriptions":["LP"]}],
                 "images":%s,"labels":[{"name":"%s"}],
                 "lowest_price":20.78,"num_for_sale":3,
                 "uri":"https://www.discogs.com/release/%d"}
                """.formatted(id, r.title(), r.country(), r.artist(), images, r.label(), id);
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
        jdbcTemplate.update("delete from external_product_sync");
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
    }
}
