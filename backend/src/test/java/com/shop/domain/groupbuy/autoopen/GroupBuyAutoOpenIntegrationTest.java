package com.shop.domain.groupbuy.autoopen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.autoopen.AutoOpenRunResult.Status;
import com.shop.domain.groupbuy.dto.GroupBuyCreateRequest;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.service.GroupBuyService;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.MediaFormat;
import com.shop.domain.product.entity.MediaInfo;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.global.exception.CustomException;
import com.shop.support.MutableClock;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 공동구매 자동 오픈·추천값 API 통합 테스트 (H2). 외부 API는 부르지 않으므로 자동 가져온 상품은 DB에 직접 만든다.
 * 스케줄러는 test 프로필에서 꺼져 있어 runOnce()를 직접 부른다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
@TestPropertySource(properties = "app.group-buy-auto-open.enabled=true")
class GroupBuyAutoOpenIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final AtomicInteger NEXT_EXTERNAL_ID = new AtomicInteger(500_000);

    @Autowired GroupBuyAutoOpenService autoOpenService;
    @Autowired GroupBuyService groupBuyService;
    @Autowired GroupBuyRepository groupBuyRepository;
    @Autowired ProductRepository productRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired MutableClock clock;

    Category category;

    @BeforeEach
    void setUp() {
        cleanUp();
        category = categoryRepository.save(Category.create("음반"));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("자동 가져온 상품에 OPEN이 없으면 기본값으로 연다 (2LP 한정: 63,100원, 배송비 #41 구간 12,000 / 12,000 / 9,000)")
    void opensWithDefaults() throws Exception {
        Product product = autoImported(new MediaInfo(MediaFormat.VINYL, 2, true, false), "일본");
        LocalDateTime now = LocalDateTime.now(clock);

        AutoOpenRunResult result = autoOpenService.runOnce();

        assertThat(result.status()).isEqualTo(Status.COMPLETED);
        assertThat(result.opened()).isEqualTo(1);
        GroupBuy groupBuy = onlyOpen(product);
        assertThat(groupBuy.getItemPrice()).isEqualTo(63_100);
        assertThat(groupBuy.getOriginCountry()).isEqualTo("일본");
        assertThat(groupBuy.getTotalShippingFee()).isEqualTo(120_000);
        assertThat(groupBuy.getSoloShippingFee()).isEqualTo(25_000);
        assertThat(groupBuy.getShippingFeeTier1()).isEqualTo(12_000);
        assertThat(groupBuy.getShippingFeeTier2()).isEqualTo(12_000);
        assertThat(groupBuy.getShippingFeeTier3()).isEqualTo(9_000);
        assertThat(groupBuy.getTargetCount()).isEqualTo(10);
        assertThat(groupBuy.getMaxCount()).isEqualTo(30);
        assertThat(groupBuy.getMaxPerMember()).isEqualTo(3);
        assertThat(groupBuy.getStartAt()).isEqualToIgnoringNanos(now);
        assertThat(Duration.between(groupBuy.getStartAt(), groupBuy.getEndAt())).isEqualTo(Duration.ofDays(14));

        // 상세: 지금 참여하면 1명 → 구간1 12,000원, 절감 13,000원(52%).
        // 다음 구간 안내는 #41 경계(10명) 기준이라 "10명 더 → 12,000원"으로 지금과 같은 값이 나온다 (GroupBuy 쪽 표시, 이번 범위 밖)
        mockMvc.perform(get("/api/group-buys/{id}", groupBuy.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.perPersonShippingFee").value(12_000))
                .andExpect(jsonPath("$.data.savedShippingFee").value(13_000))
                .andExpect(jsonPath("$.data.savingRate").value(52))
                .andExpect(jsonPath("$.data.shippingFeeTiers.length()").value(3))
                .andExpect(jsonPath("$.data.shippingFeeTiers[2].shippingFee").value(9_000))
                .andExpect(jsonPath("$.data.nextTierParticipantsNeeded").value(10))
                .andExpect(jsonPath("$.data.nextTierShippingFee").value(12_000));
    }

    @Test
    @DisplayName("형식별 기본값: CD 6,000 / 카세트 5,000 / 그 외 형식(OTHER로 저장됨)은 30,000원, 1인 10,000원")
    void formats() {
        Product cd = autoImported(new MediaInfo(MediaFormat.CD, 1, false, false), "미국");
        Product cassette = autoImported(new MediaInfo(MediaFormat.CASSETTE, 1, false, false), "영국");
        Product other = autoImported(new MediaInfo(MediaFormat.OTHER, 1, false, false), "독일");

        assertThat(autoOpenService.runOnce().opened()).isEqualTo(3);

        assertThat(onlyOpen(cd).getItemPrice()).isEqualTo(29_900);
        assertThat(onlyOpen(cd).getShippingFeeTier1()).isEqualTo(6_000);
        assertThat(onlyOpen(cassette).getItemPrice()).isEqualTo(19_000);
        assertThat(onlyOpen(cassette).getShippingFeeTier1()).isEqualTo(5_000);
        assertThat(onlyOpen(other).getItemPrice()).isEqualTo(30_000);
        assertThat(onlyOpen(other).getTotalShippingFee()).isEqualTo(100_000);
        assertThat(onlyOpen(other).getShippingFeeTier1()).isEqualTo(10_000);
    }

    @Test
    @DisplayName("형식 정보가 비어 있는 상품(이 기능 전에 가져옴)은 열지 않는다. 직접 openAuto를 불러도 empty")
    void skipsWithoutMediaInfo() {
        Product noMedia = autoImported(null, "일본");

        AutoOpenRunResult result = autoOpenService.runOnce();

        assertThat(result.candidates()).isZero();
        assertThat(result.opened()).isZero();
        assertThat(groupBuyService.openAuto(noMedia.getId(), "일본")).isEmpty();
        assertThat(groupBuyRepository.count()).isZero();
    }

    @Test
    @DisplayName("추천값 API는 형식 정보가 비어 있어도 그 외(OTHER) 1장으로 보여 준다")
    void suggestionWithoutMediaInfo() throws Exception {
        Product noMedia = autoImported(null, "일본");

        suggest(admin(), noMedia.getId(), "10").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mediaFormat").value("OTHER"))
                .andExpect(jsonPath("$.data.itemPrice").value(30_000))
                .andExpect(jsonPath("$.data.shippingFeeTier1").value(10_000))
                .andExpect(jsonPath("$.data.shippingFeeTier2").value(10_000))
                .andExpect(jsonPath("$.data.shippingFeeTier3").value(7_500));
    }

    @Test
    @DisplayName("이미 OPEN이 있거나 단종이거나 관리자가 직접 가져온(자동 가져오기 아님) 상품은 열지 않는다")
    void skips() {
        Product alreadyOpen = autoImported(MediaInfo.UNKNOWN, "일본");
        Long existing = openByAdmin(alreadyOpen);
        Product discontinued = autoImported(MediaInfo.UNKNOWN, "일본");
        discontinued.changeDiscontinued(true);
        productRepository.save(discontinued);
        Product manual = productRepository.save(Product.createExternal(category, "직접 가져온 상품", null,
                ItemCondition.NEW, "discogs", nextExternalId(), null, MediaInfo.UNKNOWN));

        AutoOpenRunResult result = autoOpenService.runOnce();

        assertThat(result.candidates()).isZero();
        assertThat(result.opened()).isZero();
        assertThat(groupBuyRepository.findAll()).extracting(GroupBuy::getId).containsExactly(existing);
        assertThat(groupBuyRepository.existsByProductIdAndStatus(discontinued.getId(), GroupBuyStatus.OPEN)).isFalse();
        assertThat(groupBuyRepository.existsByProductIdAndStatus(manual.getId(), GroupBuyStatus.OPEN)).isFalse();
    }

    @Test
    @DisplayName("SUCCESS·FAILED로 끝나면 다음 실행에서 바로 다시 연다")
    void reopensAfterClose() {
        Product success = autoImported(MediaInfo.UNKNOWN, "일본");
        Product failed = autoImported(MediaInfo.UNKNOWN, "일본");
        autoOpenService.runOnce();
        Long firstSuccess = onlyOpen(success).getId();
        Long firstFailed = onlyOpen(failed).getId();
        jdbcTemplate.update("update group_buy set status = 'SUCCESS' where group_buy_id = ?", firstSuccess);
        jdbcTemplate.update("update group_buy set status = 'FAILED' where group_buy_id = ?", firstFailed);

        AutoOpenRunResult result = autoOpenService.runOnce();

        assertThat(result.opened()).isEqualTo(2);
        assertThat(onlyOpen(success).getId()).isNotEqualTo(firstSuccess);
        assertThat(onlyOpen(failed).getId()).isNotEqualTo(firstFailed);
        assertThat(groupBuyRepository.count()).isEqualTo(4);
        // 다시 실행해도 OPEN이 있으니 더 열지 않는다
        assertThat(autoOpenService.runOnce().opened()).isZero();
    }

    @Test
    @DisplayName("원산지가 없으면(null·공백) \"해외\"")
    void defaultOriginCountry() {
        Product noCountry = autoImported(MediaInfo.UNKNOWN, null);
        Product blank = autoImported(MediaInfo.UNKNOWN, "  ");

        autoOpenService.runOnce();

        assertThat(onlyOpen(noCountry).getOriginCountry()).isEqualTo("해외");
        assertThat(onlyOpen(blank).getOriginCountry()).isEqualTo("해외");
    }

    @Test
    @DisplayName("관리자 등록과 자동 오픈이 동시에 일어나도 OPEN은 하나만 생긴다 (상품 행 잠금)")
    void concurrentWithAdmin() throws Exception {
        for (int round = 0; round < 5; round++) {
            Product product = autoImported(MediaInfo.UNKNOWN, "일본");
            ExecutorService executor = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            try {
                List<Future<Object>> results = new ArrayList<>();
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return groupBuyService.openAuto(product.getId(), "일본").orElse(null);
                }));
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        return groupBuyService.createGroupBuy(adminRequest(product));
                    } catch (CustomException e) {
                        return e.getErrorCode();
                    }
                }));
                ready.await();
                start.countDown();
                int created = 0;
                for (Future<Object> result : results) {
                    Object value = result.get(20, TimeUnit.SECONDS);
                    if (value instanceof Long) {
                        created++;
                    } else {
                        assertThat(value).isIn(null, GroupBuyErrorCode.ALREADY_OPEN);
                    }
                }
                assertThat(created).isEqualTo(1);
                assertThat(groupBuyRepository.findAll().stream()
                        .filter(g -> g.getProduct().getId().equals(product.getId()))
                        .filter(g -> g.getStatus() == GroupBuyStatus.OPEN)).hasSize(1);
            } finally {
                executor.shutdownNow();
            }
        }
    }

    @Test
    @DisplayName("설정이 꺼져 있으면 아무것도 하지 않는다 (DISABLED)")
    void disabled() {
        autoImported(MediaInfo.UNKNOWN, "일본");
        GroupBuyAutoOpenService off = new GroupBuyAutoOpenService(
                new GroupBuyAutoOpenProperties(false, Duration.ofMinutes(7), Duration.ofMinutes(10), 20),
                groupBuyRepository, groupBuyService);

        assertThat(off.runOnce().status()).isEqualTo(Status.DISABLED);
        assertThat(groupBuyRepository.count()).isZero();
    }

    // ---------------- 추천값 API ----------------

    @Test
    @DisplayName("추천값: 구간 10·20·30에 맞춰 목표·한정·총액을 채우고, 배송비는 #41 구간 세 값 (고른 구간과 상관없이 같음)")
    void suggestion() throws Exception {
        Product product = autoImported(new MediaInfo(MediaFormat.CD, 2, false, false), "일본");
        String admin = admin();

        suggest(admin, product.getId(), "10").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mediaFormat").value("CD"))
                .andExpect(jsonPath("$.data.mediaQuantity").value(2))
                .andExpect(jsonPath("$.data.itemPrice").value(37_900))
                .andExpect(jsonPath("$.data.totalShippingFee").value(60_000))
                .andExpect(jsonPath("$.data.soloShippingFee").value(15_000))
                .andExpect(jsonPath("$.data.perPersonShippingFee").doesNotExist())
                .andExpect(jsonPath("$.data.shippingFeeTier1").value(6_000))
                .andExpect(jsonPath("$.data.shippingFeeTier2").value(6_000))
                .andExpect(jsonPath("$.data.shippingFeeTier3").value(4_500))
                .andExpect(jsonPath("$.data.targetCount").value(10))
                .andExpect(jsonPath("$.data.maxCount").value(30))
                .andExpect(jsonPath("$.data.maxPerMember").value(3));
        suggest(admin, product.getId(), "20").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalShippingFee").value(90_000))
                .andExpect(jsonPath("$.data.shippingFeeTier1").value(6_000))
                .andExpect(jsonPath("$.data.shippingFeeTier3").value(4_500))
                .andExpect(jsonPath("$.data.targetCount").value(20))
                .andExpect(jsonPath("$.data.maxCount").value(60));
        suggest(admin, product.getId(), "30").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalShippingFee").value(105_000))
                .andExpect(jsonPath("$.data.shippingFeeTier2").value(6_000))
                .andExpect(jsonPath("$.data.maxCount").value(90));
        // 구간을 안 보내면 10명
        mockMvc.perform(get("/api/admin/group-buys/suggestion").param("productId", product.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tier").value(10));
        assertThat(groupBuyRepository.count()).isZero(); // 저장하지 않는다
    }

    @Test
    @DisplayName("추천값 값을 그대로 등록 API에 보내면 등록된다 (검증 통과)")
    void suggestionCanBeSubmitted() throws Exception {
        Product product = autoImported(new MediaInfo(MediaFormat.VINYL, 1, false, true), "일본");
        String admin = admin();
        String response = suggest(admin, product.getId(), "30").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Map<?, ?> s = objectMapper.convertValue(objectMapper.readTree(response).get("data"), Map.class);
        Map<String, Object> body = new java.util.HashMap<>();
        for (String key : List.of("productId", "itemPrice", "totalShippingFee", "soloShippingFee", "shippingFeeTier1",
                "shippingFeeTier2", "shippingFeeTier3", "targetCount", "maxCount", "maxPerMember", "startAt",
                "endAt")) {
            body.put(key, s.get(key));
        }
        body.put("originCountry", "일본");

        mockMvc.perform(post("/api/admin/group-buys").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated());
        assertThat(onlyOpen(product).getItemPrice()).isEqualTo(106_000); // LP 박스 42,400 x 2.5
    }

    @Test
    @DisplayName("추천값 오류: 구간이 10·20·30이 아니면 400 COMMON_001, 없는 상품 404 PRODUCT_001, 일반 회원 403")
    void suggestionErrors() throws Exception {
        Product product = autoImported(MediaInfo.UNKNOWN, "일본");
        String admin = admin();

        suggest(admin, product.getId(), "15").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        suggest(admin, product.getId(), "0").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        suggest(admin, product.getId() + 999, "10").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_001"));
        memberRepository.save(Member.createUser("user@test.com", passwordEncoder.encode(PASSWORD), "홍길동", "user1",
                "010-1234-5678"));
        suggest(login("user@test.com"), product.getId(), "10").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
    }

    // ---------------- 도우미 ----------------

    /** 자동 가져온 외부 상품 (product + external_auto_import). mediaInfo가 null이면 형식 정보 없음 */
    private Product autoImported(MediaInfo mediaInfo, String originCountry) {
        String externalId = nextExternalId();
        Product product = productRepository.save(Product.createExternal(category, "Artist - Album " + externalId,
                null, ItemCondition.NEW, "discogs", externalId, null, mediaInfo));
        jdbcTemplate.update("insert into external_auto_import (product_id, external_source, external_id,"
                + " origin_country, created_at) values (?, 'discogs', ?, ?, ?)", product.getId(), externalId,
                originCountry, LocalDateTime.now(clock));
        return product;
    }

    private static String nextExternalId() {
        return String.valueOf(NEXT_EXTERNAL_ID.incrementAndGet());
    }

    private GroupBuy onlyOpen(Product product) {
        List<GroupBuy> open = groupBuyRepository.findAll().stream()
                .filter(g -> g.getProduct().getId().equals(product.getId()))
                .filter(g -> g.getStatus() == GroupBuyStatus.OPEN)
                .toList();
        assertThat(open).hasSize(1);
        return open.get(0);
    }

    private Long openByAdmin(Product product) {
        return groupBuyService.createGroupBuy(adminRequest(product));
    }

    private GroupBuyCreateRequest adminRequest(Product product) {
        LocalDateTime now = LocalDateTime.now(clock);
        return new GroupBuyCreateRequest(product.getId(), "일본", 45_000, 120_000, 25_000, 15_000, 10_000, 6_000,
                10, 30, 3, now, now.plusDays(7));
    }

    private ResultActions suggest(String token, Long productId, String tier) throws Exception {
        return mockMvc.perform(get("/api/admin/group-buys/suggestion")
                .param("productId", productId.toString()).param("tier", tier)
                .header(HttpHeaders.AUTHORIZATION, token));
    }

    private String admin() throws Exception {
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        return login("admin@test.com");
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return "Bearer " + objectMapper.readTree(body).at("/data/accessToken").asText();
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
