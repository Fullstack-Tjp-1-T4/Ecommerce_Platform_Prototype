package com.shop.domain.external.refresh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.external.client.RequestRateLimiter;
import com.shop.domain.external.client.discogs.DiscogsProductClient;
import com.shop.domain.external.client.discogs.DiscogsProperties;
import com.shop.domain.external.dto.ExternalProductImportRequest;
import com.shop.domain.external.service.ExternalProductImportService;
import com.shop.domain.groupbuy.autoopen.AutoOpenRunResult;
import com.shop.domain.groupbuy.autoopen.GroupBuyAutoOpenService;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * 형식 정보가 없는 기존 외부 상품(이 기능 전에 자동 가져옴): 자동 오픈은 건너뛰고,
 * 6시간 갱신이 외부 상세를 다시 읽어 형식 정보를 채우면 다음 자동 오픈에서 형식에 맞는 가격으로 열린다.
 * Discogs는 MockRestServiceServer로 바꿔 끼운다 (실제 호출 없음).
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {"app.external-product-refresh.enabled=true",
        "app.group-buy-auto-open.enabled=true"})
class AutoOpenAfterRefreshIntegrationTest {

    private static final String BASE_URL = "https://api.discogs.test";
    private static final Pattern RELEASE = Pattern.compile("/releases/(\\d+)$");
    private static final AtomicInteger NEXT_BASE = new AtomicInteger(90_000);
    private static final String TWO_LP_LIMITED =
            "[{\"name\":\"Vinyl\",\"qty\":\"2\",\"descriptions\":[\"LP\",\"Limited Edition\"]}]";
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
    @Autowired GroupBuyAutoOpenService autoOpenService;
    @Autowired CategoryRepository categoryRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired Clock clock;

    /** 외부 ID → formats[] JSON (없으면 Vinyl 1장) */
    final Map<Integer, String> formats = new ConcurrentHashMap<>();
    int base;
    Long categoryId;

    @BeforeEach
    void setUp() {
        cleanUp();
        base = NEXT_BASE.getAndAdd(100);
        server.reset();
        server.expect(manyTimes(), requestTo(Matchers.matchesPattern(".*/releases/\\d+")))
                .andRespond(request -> {
                    Matcher m = RELEASE.matcher(request.getURI().getPath());
                    m.find();
                    int id = Integer.parseInt(m.group(1));
                    return withSuccess(body(id, formats.getOrDefault(id,
                            "[{\"name\":\"Vinyl\",\"qty\":\"1\",\"descriptions\":[\"LP\"]}]")),
                            MediaType.APPLICATION_JSON).createResponse(request);
                });
        categoryId = categoryRepository.save(Category.create("음반")).getId();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("형식 정보 없는 상품은 자동 오픈 안 됨 → 갱신이 형식 정보를 채우면 다음 실행에서 열리고 가격이 형식에 맞다 (2LP 한정 63,100원)")
    void opensAfterRefreshFillsMediaInfo() {
        formats.put(base + 1, TWO_LP_LIMITED);
        long productId = legacyAutoImported(1);

        AutoOpenRunResult before = autoOpenService.runOnce();

        assertThat(before.opened()).isZero();
        assertThat(groupBuyCount(productId)).isZero();

        makeDue(productId);
        refreshService.runOnce();

        Map<String, Object> product = product(productId);
        assertThat(product.get("media_format")).isEqualTo("VINYL");
        assertThat(product.get("media_quantity")).isEqualTo(2);
        assertThat(product.get("is_limited")).isEqualTo(true);
        assertThat(product.get("is_box_set")).isEqualTo(false);

        AutoOpenRunResult after = autoOpenService.runOnce();

        assertThat(after.opened()).isEqualTo(1);
        Map<String, Object> groupBuy = openGroupBuy(productId);
        assertThat(groupBuy.get("item_price")).isEqualTo(63_100); // (42,400 + 15,000) x 1.1
        assertThat(groupBuy.get("total_shipping_fee")).isEqualTo(120_000);
        assertThat(groupBuy.get("solo_shipping_fee")).isEqualTo(25_000);
        assertThat(groupBuy.get("shipping_fee_tier1")).isEqualTo(12_000);
        assertThat(groupBuy.get("shipping_fee_tier2")).isEqualTo(12_000);
        assertThat(groupBuy.get("shipping_fee_tier3")).isEqualTo(9_000);
    }

    @Test
    @DisplayName("갱신으로 채운 형식이 CD 박스세트(컬러)면 박스·한정 규칙대로: 29,900 x 2.5 x 1.1 = 82,225 → 82,200원, CD 배송비 6,000 / 6,000 / 4,500")
    void boxSetPriceAfterRefresh() {
        formats.put(base + 1, "[{\"name\":\"Box Set\",\"qty\":\"1\"},"
                + "{\"name\":\"CD\",\"qty\":\"4\",\"descriptions\":[\"Album\"],\"text\":\"Clear\"}]");
        long productId = legacyAutoImported(1);
        makeDue(productId);

        refreshService.runOnce();
        autoOpenService.runOnce();

        Map<String, Object> groupBuy = openGroupBuy(productId);
        assertThat(groupBuy.get("item_price")).isEqualTo(82_200);
        assertThat(groupBuy.get("total_shipping_fee")).isEqualTo(60_000);
        assertThat(groupBuy.get("shipping_fee_tier1")).isEqualTo(6_000);
        assertThat(groupBuy.get("shipping_fee_tier2")).isEqualTo(6_000);
        assertThat(groupBuy.get("shipping_fee_tier3")).isEqualTo(4_500);
    }

    @Test
    @DisplayName("외부 형식 목록이 비어 있으면 형식 정보를 채우지 않고, 자동 오픈도 계속 건너뛴다")
    void emptyFormatsKeepsSkipping() {
        long productId = legacyAutoImported(1);
        formats.put(base + 1, "[]");
        makeDue(productId);

        refreshService.runOnce();

        assertThat(product(productId).get("media_format")).isNull();
        assertThat(syncRow(productId).get("last_checked_at")).isNotNull(); // 갱신 자체는 됨
        assertThat(autoOpenService.runOnce().opened()).isZero();
        assertThat(groupBuyCount(productId)).isZero();
    }

    @Test
    @DisplayName("외부 형식이 바뀌면 형식 정보도 바뀐다. 이미 열린 공동구매 가격은 열 때 고정이라 그대로")
    void mediaInfoFollowsExternalChange() {
        long productId = importProduct(1, true); // Vinyl 1장, 자동 가져온 상품
        autoOpenService.runOnce();
        assertThat(openGroupBuy(productId).get("item_price")).isEqualTo(42_400);

        formats.put(base + 1, TWO_LP_LIMITED);
        makeDue(productId);
        refreshService.runOnce();

        assertThat(product(productId).get("media_quantity")).isEqualTo(2);
        assertThat(product(productId).get("is_limited")).isEqualTo(true);
        assertThat(openGroupBuy(productId).get("item_price")).isEqualTo(42_400);
    }

    // ---- helpers ----

    /** 이 기능 전에 자동 가져온 상품 흉내: 가져온 뒤 형식 정보를 비우고 external_auto_import 줄을 만든다 */
    private long legacyAutoImported(int offset) {
        long productId = importProduct(offset, true);
        jdbcTemplate.update("update product set media_format = null, media_quantity = null, is_limited = null,"
                + " is_box_set = null where product_id = ?", productId);
        return productId;
    }

    private long importProduct(int offset, boolean autoImported) {
        String externalId = String.valueOf(base + offset);
        long productId = importService.importProduct(externalId,
                new ExternalProductImportRequest(categoryId, ItemCondition.NEW, null)).productId();
        if (autoImported) {
            jdbcTemplate.update("insert into external_auto_import (product_id, external_source, external_id,"
                    + " origin_country, created_at) values (?, 'discogs', ?, '일본', ?)", productId, externalId,
                    LocalDateTime.now(clock));
        }
        return productId;
    }

    private void makeDue(long productId) {
        jdbcTemplate.update("update external_product_sync set last_checked_at = ? where product_id = ?",
                LocalDateTime.now(clock).minusHours(6), productId);
    }

    private Map<String, Object> product(long productId) {
        return jdbcTemplate.queryForMap("select * from product where product_id = ?", productId);
    }

    private Map<String, Object> syncRow(long productId) {
        return jdbcTemplate.queryForMap("select * from external_product_sync where product_id = ?", productId);
    }

    private Map<String, Object> openGroupBuy(long productId) {
        return jdbcTemplate.queryForMap("select * from group_buy where product_id = ? and status = 'OPEN'",
                productId);
    }

    private int groupBuyCount(long productId) {
        return jdbcTemplate.queryForObject("select count(*) from group_buy where product_id = ?", Integer.class,
                productId);
    }

    private static String body(int id, String formats) {
        return """
                {"id":%d,"title":"Album %d","country":"Japan","year":1997,
                 "artists":[{"name":"Artist %d","join":""}],
                 "formats":%s,
                 "images":[{"type":"primary","uri":"https://i.discogs.com/%d.jpg"}],
                 "labels":[{"name":"Label"}],
                 "uri":"https://www.discogs.com/release/%d"}
                """.formatted(id, id, id, formats, id, id);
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
