package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.domain.cart.repository.CartItemRepository;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.member.service.DevUserInitializer;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.product.service.DevCatalogInitializer;
import com.shop.domain.product.service.ProductImageService;
import com.shop.domain.product.support.ClassPathImageFile;
import com.shop.global.file.FileStorageProperties;
import com.shop.global.file.FileStorageService;
import com.shop.support.MutableClock;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/** dev 프로필 시연 데이터 (DevCatalogInitializer). test 프로필에서는 빈이 없으므로 직접 만들어 실행한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
@TestPropertySource(properties = "app.file.upload-dir=build/test-uploads")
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
    @Autowired ProductImageService productImageService;
    @Autowired FileStorageService fileStorageService;
    @Autowired FileStorageProperties fileStorageProperties;

    DevCatalogInitializer initializer;

    @BeforeEach
    void setUp() {
        cleanUp();
        initializer = new DevCatalogInitializer(categoryRepository, productRepository, groupBuyRepository,
                cartItemRepository, memberRepository, productImageService, jdbcTemplate, entityManager, clock);
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 카테고리 5(음반·미디어 포함, 상품 없음) · 상품 11 · 공동구매 10건(OPEN 5, SUCCESS 3, FAILED 2), 배송 단계 READY·SHIPPING·DELIVERED")
    void seedCounts() {
        saveUser1();
        seed();

        assertThat(count("category")).isEqualTo(5);
        assertThat(jdbcTemplate.queryForObject("select count(*) from category where name = '음반·미디어'", Long.class))
                .isEqualTo(1L);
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
        assertThat(count("product_image")).isEqualTo(33);
        assertThat(jdbcTemplate.queryForList("select thumbnail_url from product", String.class))
                .hasSize(11)
                .allSatisfy(url -> assertThat(url).matches("/uploads/products/\\d+/[0-9a-f-]{36}\\.jpg"));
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
        // 상세 화면 예시: 개별 38,000원, 구간 23,800 / 15,900 / 9,500원. 지금 6명이라 7번째 참여자는 23,800원,
        // 4명 더 모이면(10명) 15,900원
        mockMvc.perform(get("/api/products").param("keyword", "피규어"))
                .andExpect(jsonPath("$.data.content[0].groupBuy.perPersonShippingFee").value(23800))
                .andExpect(jsonPath("$.data.content[0].groupBuy.shippingFeeTiers[0].shippingFee").value(23800))
                .andExpect(jsonPath("$.data.content[0].groupBuy.shippingFeeTiers[1].shippingFee").value(15900))
                .andExpect(jsonPath("$.data.content[0].groupBuy.shippingFeeTiers[2].shippingFee").value(9500))
                .andExpect(jsonPath("$.data.content[0].groupBuy.nextTierParticipantsNeeded").value(4))
                .andExpect(jsonPath("$.data.content[0].groupBuy.nextTierShippingFee").value(15900))
                .andExpect(jsonPath("$.data.content[0].groupBuy.finalShippingFee").doesNotExist());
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
    @DisplayName("4. 두 번 실행해도 그대로: 카테고리 5·상품 11·이미지 33·공동구매 10·장바구니 2, 두 번째는 시연 상품이 있어 건너뜀")
    void runTwice() {
        saveUser1();
        seed();
        seed();
        assertThat(count("category")).isEqualTo(5);
        assertThat(count("product")).isEqualTo(11);
        assertThat(count("product_image")).isEqualTo(33);
        assertThat(count("group_buy")).isEqualTo(10);
        assertThat(count("cart_item")).isEqualTo(2);
        assertThat(jdbcTemplate.queryForList("select name from category group by name having count(*) > 1",
                String.class)).as("중복 카테고리 이름").isEmpty();
    }

    @Test
    @DisplayName("4-1. 다른 상품·카테고리가 이미 있는 DB (로컬 [테스트] 상품): 시연 데이터가 생기고 기존 데이터는 그대로")
    void seedsAlongsideOtherProducts() {
        Category existing = categoryRepository.save(Category.create("피규어"));
        Product other = productRepository.save(Product.create(existing, "[테스트] Gundam RX-78 한정판", "테스트 상품", null,
                ItemCondition.NEW));

        seed();

        assertThat(count("category")).isEqualTo(6);
        assertThat(count("product")).isEqualTo(12);
        assertThat(count("group_buy")).isEqualTo(10);
        assertThat(jdbcTemplate.queryForList("select name from product where category_id = ?", String.class,
                existing.getId())).containsExactly("[테스트] Gundam RX-78 한정판");
        assertThat(productRepository.findById(other.getId()).orElseThrow().getDescription()).isEqualTo("테스트 상품");

        seed();
        assertThat(count("product")).as("두 번째는 건너뜀").isEqualTo(12);
        assertThat(count("category")).isEqualTo(6);
    }

    @Test
    @DisplayName("4-2. \"음반·미디어\"가 이미 있는 DB (외부 상품 자동 가져오기가 먼저 만든 경우): 그 카테고리를 재사용, 중복 없음")
    void reusesExistingMediaCategory() {
        Category media = categoryRepository.save(Category.create("음반·미디어"));
        productRepository.save(Product.create(media, "City Pop LP", "자동 가져온 외부 상품", null, ItemCondition.NEW));

        seed();

        assertThat(count("category")).isEqualTo(5);
        assertThat(jdbcTemplate.queryForList("select category_id from category where name = '음반·미디어'", Long.class))
                .containsExactly(media.getId());
        assertThat(jdbcTemplate.queryForList("select name from category group by name having count(*) > 1",
                String.class)).isEmpty();
        assertThat(count("product")).isEqualTo(12);
        assertThat(count("group_buy")).isEqualTo(10);
    }

    @Test
    @DisplayName("4-3. 시연 상품과 이름만 같은 일반 상품(설명이 다름)은 시연 상품으로 보지 않는다")
    void sameNameButNotDemo() {
        Category living = categoryRepository.save(Category.create("리빙·가전"));
        productRepository.save(Product.create(living, "스테인리스 텀블러", "직접 등록한 텀블러", null, ItemCondition.NEW));

        seed();

        assertThat(count("category")).as("리빙·가전 재사용").isEqualTo(5);
        assertThat(count("product")).isEqualTo(12);
        assertThat(jdbcTemplate.queryForObject("select count(*) from product where name = '스테인리스 텀블러'", Long.class))
                .isEqualTo(2);
        assertThat(DevCatalogInitializer.isDemoProduct("스테인리스 텀블러", "직접 등록한 텀블러")).isFalse();
        assertThat(DevCatalogInitializer.isDemoProduct("스테인리스 텀블러", "스테인리스 텀블러 (시연용 상품)")).isTrue();
    }

    @Test
    @DisplayName("5. 실행 프로필은 팀장님 시연 회원과 같은 조건 (dev에서만, prod·test 제외)")
    void profile() {
        assertThat(DevCatalogInitializer.class.getAnnotation(Profile.class).value())
                .containsExactly(DevUserInitializer.class.getAnnotation(Profile.class).value());
    }

    @Test
    @DisplayName("5-1. 운영(prod)에서는 실행되지 않음: dev만 켜졌을 때만 실행, prod·test가 같이 켜지면 실행 안 함")
    void notInProd() {
        String expression = DevCatalogInitializer.class.getAnnotation(Profile.class).value()[0];
        Profiles profiles = Profiles.of(expression);

        assertThat(profiles.matches(Set.of("dev")::contains)).isTrue();
        assertThat(profiles.matches(Set.of("prod")::contains)).isFalse();
        assertThat(profiles.matches(Set.of("dev", "prod")::contains)).isFalse();
        assertThat(profiles.matches(Set.of("test")::contains)).isFalse();
        assertThat(profiles.matches(Set.of("dev", "test")::contains)).isFalse();
        assertThat(profiles.matches(Set.<String>of()::contains)).as("프로필 없음").isFalse();
    }

    @Test
    @DisplayName("6. 예시 이미지: 상품 11개 모두 3장(sort_order 1~3), 썸네일은 첫 장, 파일 저장·GET 200(image/jpeg), 다시 실행해도 파일 그대로")
    void sampleImages() throws Exception {
        seed();

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "select p.product_id, p.thumbnail_url, i.image_url, i.sort_order from product p"
                        + " join product_image i on i.product_id = p.product_id order by p.product_id, i.sort_order");
        Map<Object, List<Map<String, Object>>> byProduct = rows.stream().collect(
                java.util.stream.Collectors.groupingBy(r -> r.get("product_id")));
        assertThat(byProduct).hasSize(11);
        byProduct.forEach((productId, images) -> {
            assertThat(images).extracting(r -> ((Number) r.get("sort_order")).intValue()).containsExactly(1, 2, 3);
            assertThat(images.get(0).get("thumbnail_url")).isEqualTo(images.get(0).get("image_url"));
            assertThat(images).allSatisfy(r -> assertThat((String) r.get("image_url"))
                    .startsWith("/uploads/products/" + productId + "/"));
        });

        List<String> urls = rows.stream().map(r -> (String) r.get("image_url")).toList();
        assertThat(urls).doesNotHaveDuplicates().allSatisfy(url -> assertThat(storedFile(url)).isRegularFile());
        // 33장 모두 AI 생성 사진(jpg)
        assertThat(urls).hasSize(33).allSatisfy(url -> assertThat(url).endsWith(".jpg"));
        for (String url : urls) {
            mockMvc.perform(get(url))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", "image/jpeg"))
                    .andExpect(content().bytes(Files.readAllBytes(storedFile(url))));
        }

        // 상품 상세 API의 갤러리(images)에도 3장
        Object productId = rows.get(0).get("product_id");
        mockMvc.perform(get("/api/products/" + productId))
                .andExpect(jsonPath("$.data.images.length()").value(3))
                .andExpect(jsonPath("$.data.images[0].imageUrl").value(urls.get(0)));

        long filesBefore = countStoredFiles();
        seed();
        assertThat(count("product_image")).isEqualTo(33);
        assertThat(countStoredFiles()).isEqualTo(filesBefore);
    }

    @Test
    @DisplayName("6-1. 이미지 순서: 상품마다 ③ 사용 장면 → ① 대표 → ② 디테일, 썸네일(메인·목록 카드)은 ③ 사진, 상세 갤러리도 같은 순서")
    void sampleImageOrderAndThumbnail() throws Exception {
        seed();

        assertThat(IMAGE_KEYS).hasSize(11);
        IMAGE_KEYS.forEach((name, key) -> {
            Long productId = jdbcTemplate.queryForObject(
                    "select product_id from product where name = ?", Long.class, name);
            List<String> urls = jdbcTemplate.queryForList(
                    "select image_url from product_image where product_id = ? order by sort_order", String.class, productId);
            String thumbnailUrl = jdbcTemplate.queryForObject(
                    "select thumbnail_url from product where product_id = ?", String.class, productId);

            assertThat(urls).as(name).hasSize(3);
            assertThat(storedBytes(urls.get(0))).as(name + " 1번째 = ③ 사용 장면").isEqualTo(sampleBytes(key, 3));
            assertThat(storedBytes(urls.get(1))).as(name + " 2번째 = ① 대표").isEqualTo(sampleBytes(key, 1));
            assertThat(storedBytes(urls.get(2))).as(name + " 3번째 = ② 디테일").isEqualTo(sampleBytes(key, 2));
            assertThat(storedBytes(thumbnailUrl)).as(name + " 썸네일 = ③ 사용 장면").isEqualTo(sampleBytes(key, 3));
            assertThat(thumbnailUrl).isEqualTo(urls.get(0));
        });

        // 상품 목록 API(메인·목록 카드)의 thumbnailUrl이 ③ 사진
        String json = mockMvc.perform(get("/api/products").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(11))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        List<Map<String, Object>> cards = com.jayway.jsonpath.JsonPath.read(json, "$.data.content[*]");
        assertThat(cards).hasSize(11).allSatisfy(card -> {
            String key = IMAGE_KEYS.get((String) card.get("name"));
            assertThat(storedBytes((String) card.get("thumbnailUrl"))).as((String) card.get("name"))
                    .isEqualTo(sampleBytes(key, 3));
        });

        // 상세 API 갤러리: ③ → ① → ②
        Long potId = jdbcTemplate.queryForObject(
                "select product_id from product where name = ?", Long.class, DevCatalogInitializer.DELIVERED_PRODUCT_NAME);
        String detail = mockMvc.perform(get("/api/products/" + potId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        List<String> gallery = com.jayway.jsonpath.JsonPath.read(detail, "$.data.images[*].imageUrl");
        assertThat(gallery).hasSize(3);
        assertThat(storedBytes(gallery.get(0))).isEqualTo(sampleBytes("pot", 3));
        assertThat(storedBytes(gallery.get(1))).isEqualTo(sampleBytes("pot", 1));
        assertThat(storedBytes(gallery.get(2))).isEqualTo(sampleBytes("pot", 2));
    }

    @Test
    @DisplayName("7. 1인당 최대 구매 수량: 모든 공동구매가 1 ≤ max_per_member ≤ floor(한정 수량 / 목표 인원), "
            + "시연 판매 수량·장바구니 수량도 그 제한 안")
    void maxPerMemberFollowsRule() {
        saveUser1();
        seed();

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "select target_count, max_count, max_per_member, participant_count, current_count from group_buy");
        assertThat(rows).hasSize(10).allSatisfy(row -> {
            int target = ((Number) row.get("target_count")).intValue();
            int max = ((Number) row.get("max_count")).intValue();
            int perMember = ((Number) row.get("max_per_member")).intValue();
            int participants = ((Number) row.get("participant_count")).intValue();
            int sold = ((Number) row.get("current_count")).intValue();
            assertThat(perMember).isBetween(1, max / target).isEqualTo(GroupBuy.maxAllowedPerMember(max, target));
            assertThat((long) participants * perMember).as("참여 인원 x 1인 최대 ≥ 판매 수량").isGreaterThanOrEqualTo(sold);
        });
        assertThat(jdbcTemplate.queryForObject("select count(*) from cart_item c join group_buy g"
                + " on c.group_buy_id = g.group_buy_id where c.quantity > g.max_per_member", Long.class)).isZero();
    }

    @Test
    @DisplayName("8. 인원 구간 배송비: 모든 공동구매가 구간1 ≥ 구간2 ≥ 구간3 ≤ 개별 배송비, 목표 달성 공동구매는 최종 인원 구간으로 확정")
    void shippingFeeTiersFollowRule() {
        saveUser1();
        seed();

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("select solo_shipping_fee, shipping_fee_tier1,"
                + " shipping_fee_tier2, shipping_fee_tier3, final_shipping_fee, status, participant_count from group_buy");
        assertThat(rows).hasSize(10).allSatisfy(row -> {
            ShippingFeeTiers tiers = new ShippingFeeTiers(((Number) row.get("shipping_fee_tier1")).intValue(),
                    ((Number) row.get("shipping_fee_tier2")).intValue(),
                    ((Number) row.get("shipping_fee_tier3")).intValue());
            assertThat(tiers.isValid()).isTrue();
            assertThat(tiers.tier1()).isLessThanOrEqualTo(((Number) row.get("solo_shipping_fee")).intValue());
            Number finalFee = (Number) row.get("final_shipping_fee");
            if ("SUCCESS".equals(row.get("status"))) {
                assertThat(finalFee.intValue())
                        .isEqualTo(tiers.feeFor(((Number) row.get("participant_count")).intValue()));
            } else {
                assertThat(finalFee).isNull();
            }
        });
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

    /** 상품명 → 예시 이미지 키 (DevCatalogInitializer의 상품 목록과 같게) */
    static final Map<String, String> IMAGE_KEYS = Map.ofEntries(
            Map.entry("애니 캐릭터 한정 피규어", "figure"), Map.entry("레트로 휴대용 게임기", "game"),
            Map.entry("한정판 러닝화", "shoes"), Map.entry("빈티지 데님 재킷", "denim"),
            Map.entry("비건 선크림 세트", "sunscreen"), Map.entry("시카 진정 크림", "cream"),
            Map.entry("무쇠 주물 냄비", "pot"), Map.entry("핸드드립 커피 세트", "coffee"),
            Map.entry("구형 블루투스 스피커", "speaker"), Map.entry("단종 한정 아크릴 스탠드", "stand"),
            Map.entry("스테인리스 텀블러", "tumbler"));

    private byte[] storedBytes(String url) {
        try {
            return Files.readAllBytes(storedFile(url));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static byte[] sampleBytes(String key, int number) {
        return ClassPathImageFile.of(DevCatalogInitializer.sampleImagePath(key, number)).getBytes();
    }

    private Path storedFile(String url) {
        return fileStorageProperties.uploadRoot().resolve(url.substring("/uploads/".length()));
    }

    private long countStoredFiles() throws IOException {
        Path products = fileStorageProperties.uploadRoot().resolve("products");
        if (!Files.exists(products)) {
            return 0;
        }
        try (var paths = Files.walk(products)) {
            return paths.filter(Files::isRegularFile).count();
        }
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
        // 시드가 업로드 폴더(build/test-uploads)에 복사한 예시 이미지도 지운다
        jdbcTemplate.queryForList("select image_url from product_image", String.class)
                .forEach(fileStorageService::delete);
        jdbcTemplate.update("delete from product_image");
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
