package com.shop.domain.product.service;

import com.shop.domain.cart.entity.CartItem;
import com.shop.domain.cart.repository.CartItemRepository;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.product.support.ClassPathImageFile;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * dev 프로필 시연용 카테고리·상품·공동구매·장바구니 데이터 (백엔드B).
 * - 시연 상품이 아직 없을 때만 넣는다 (다른 상품·카테고리가 있어도 넣는다). 한 트랜잭션이라 전부 들어가거나 하나도 안 들어간다.
 *   시연 상품 = 이름이 DEMO_PRODUCT_NAMES 중 하나이고 설명이 "{이름} (시연용 상품)"인 상품 (isDemoProduct).
 * - 카테고리는 이름(앞뒤 공백 제거, 대소문자 무시)으로 찾아 있으면 그대로 쓰고, 없을 때만 만든다
 *   (예: 외부 상품 자동 가져오기가 먼저 만든 "음반·미디어"). 카테고리 등록 API의 같은 이름 규칙(CATEGORY_002)과 같다.
 * - 날짜는 서버 시작 시각 기준이라, 시연 직전에는 시연 데이터를 지우고 다시 실행한다.
 * - 회원 시드(DevUserInitializer, ApplicationRunner)가 끝난 뒤 실행되도록 ApplicationReadyEvent에서 돈다.
 *   주문·리뷰 시드(DevOrderReviewInitializer, @Order(2))보다 먼저 돈다 (@Order(1)).
 * - 참여 인원·판매 수량은 원래 결제 승인(백엔드C GroupBuyParticipationService)에서만 바뀌지만,
 *   시연 데이터는 주문 없이 JDBC로 직접 넣는다. 상태 변경은 GroupBuy의 close()·changeShippingStatus()를 그대로 쓴다.
 * - 상품 이미지는 클래스패스 sample-images/{키}-1~3.jpg(AI로 생성한 예시 사진, 600×600)를 관리자 업로드와 같은
 *   ProductImageService로 업로드 폴더에 복사해 등록한다. 파일 번호는 ① 대표 컷, ② 디테일 컷, ③ 사용 장면 컷이고,
 *   등록 순서는 ③ → ① → ② (IMAGE_ORDER)라 ③ 사용 장면 컷이 썸네일(첫 장)이 된다. 상세 갤러리도 이 순서다.
 */
@Slf4j
@Component
@Profile("dev & !prod & !test")
@RequiredArgsConstructor
public class DevCatalogInitializer {

    /** 예시 이미지 위치 (src/main/resources). 상품마다 {키}-1.jpg(대표) · {키}-2.jpg(디테일) · {키}-3.jpg(사용 장면) */
    static final String SAMPLE_IMAGE_DIR = "sample-images/";
    /** 등록 순서: ③ 사용 장면 → ① 대표 → ② 디테일. 첫 장(③)이 썸네일 */
    public static final List<Integer> IMAGE_ORDER = List.of(3, 1, 2);

    /** 장바구니를 넣을 시연 회원 (DevUserInitializer가 만든다) */
    static final String CART_MEMBER_EMAIL = "user1@test.com";

    /** 주문·리뷰 시드(DevOrderReviewInitializer)가 공동구매를 찾을 때 쓰는 상품명 */
    public static final String SHIPPING_PRODUCT_NAME = "시카 진정 크림";
    public static final String DELIVERED_PRODUCT_NAME = "무쇠 주물 냄비";
    public static final String FAILED_PRODUCT_NAME = "구형 블루투스 스피커";

    /** 시연 상품 설명 끝에 붙는 표시. 설명 = 상품명 + 이 값 */
    public static final String DEMO_DESCRIPTION_SUFFIX = " (시연용 상품)";

    /** 시연 상품 이름 11개 (seed()에서 만드는 순서대로) */
    public static final List<String> DEMO_PRODUCT_NAMES = List.of(
            "애니 캐릭터 한정 피규어", "레트로 휴대용 게임기", "한정판 러닝화", "빈티지 데님 재킷", "비건 선크림 세트",
            SHIPPING_PRODUCT_NAME, DELIVERED_PRODUCT_NAME, "핸드드립 커피 세트", FAILED_PRODUCT_NAME,
            "단종 한정 아크릴 스탠드", "스테인리스 텀블러");

    /** 시연 카테고리 이름. 음반·미디어는 외부 상품(Discogs) 가져오기 시연용 빈 카테고리 */
    static final String FIGURE = "피규어·굿즈";
    static final String FASHION = "패션";
    static final String BEAUTY = "뷰티";
    static final String LIVING = "리빙·가전";
    static final String MEDIA = "음반·미디어";

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final GroupBuyRepository groupBuyRepository;
    private final CartItemRepository cartItemRepository;
    private final MemberRepository memberRepository;
    private final ProductImageService productImageService;
    private final JdbcTemplate jdbcTemplate;
    private final EntityManager entityManager;
    private final Clock clock;

    @EventListener(ApplicationReadyEvent.class)
    @Order(1)
    @Transactional
    public void onApplicationReady() {
        seed();
    }

    /** 시연 데이터를 넣는다. 시연 상품이 이미 있으면 건너뛴다. (트랜잭션 안에서 호출) */
    public void seed() {
        if (hasDemoProducts()) {
            log.info("[DevCatalogInitializer] 시연 상품이 이미 있어 시연 데이터 생성을 건너뜁니다.");
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);

        List<Category> existing = new ArrayList<>(categoryRepository.findAll());
        int before = existing.size();
        Category figure = findOrCreateCategory(existing, FIGURE);
        Category fashion = findOrCreateCategory(existing, FASHION);
        Category beauty = findOrCreateCategory(existing, BEAUTY);
        Category living = findOrCreateCategory(existing, LIVING);
        // 외부 상품(Discogs) 가져오기 시연용 카테고리. 자동 가져오기가 먼저 만들었으면 그대로 쓴다
        findOrCreateCategory(existing, MEDIA);
        int created = existing.size() - before;

        // 모집 중: 모집률 30%, D-10
        GroupBuy figureOpen = groupBuy(product(figure, "애니 캐릭터 한정 피규어", "figure", ItemCondition.NEW, false),
                "일본", 45000, 190000, 38000, 20, 50, 6, 6, now.minusDays(2), now.plusDays(10));
        // 모집 중: 모집률 85%, D-5
        groupBuy(product(figure, "레트로 휴대용 게임기", "game", ItemCondition.USED, false),
                "일본", 89000, 120000, 25000, 20, 40, 17, 18, now.minusDays(3), now.plusDays(5));
        // 마감 임박: 6시간 뒤 마감, 모집률 120%
        groupBuy(product(fashion, "한정판 러닝화", "shoes", ItemCondition.NEW, false),
                "미국", 159000, 300000, 45000, 20, 60, 24, 26, now.minusDays(6), now.plusHours(6));
        // 거의 품절: 한정 30개 중 28개 판매
        groupBuy(product(fashion, "빈티지 데님 재킷", "denim", ItemCondition.USED, false),
                "미국", 72000, 150000, 30000, 15, 30, 14, 28, now.minusDays(4), now.plusDays(7));

        // 목표 달성 + 배송 준비
        GroupBuy readyGroupBuy = groupBuy(product(beauty, "비건 선크림 세트", "sunscreen", ItemCondition.NEW, false),
                "프랑스", 32000, 100000, 18000, 10, 40, 12, 15, now.minusDays(20), now.minusDays(5));
        closeAndShip(readyGroupBuy, now, ShippingStatus.READY);
        // 목표 달성 + 배송 중
        GroupBuy shippingGroupBuy = groupBuy(product(beauty, SHIPPING_PRODUCT_NAME, "cream", ItemCondition.NEW, false),
                "독일", 28000, 80000, 16000, 10, 30, 10, 11, now.minusDays(25), now.minusDays(10));
        closeAndShip(shippingGroupBuy, now, ShippingStatus.READY, ShippingStatus.SHIPPING);
        // 목표 달성 + 배송 완료 (3일 전). 구매 확정·리뷰 시연용
        GroupBuy deliveredGroupBuy = groupBuy(product(living, DELIVERED_PRODUCT_NAME, "pot", ItemCondition.NEW, false),
                "프랑스", 129000, 240000, 60000, 12, 30, 18, 20, now.minusDays(30), now.minusDays(15));
        closeAndShip(deliveredGroupBuy, now.minusDays(3),
                ShippingStatus.READY, ShippingStatus.SHIPPING, ShippingStatus.DELIVERED);

        // 같은 상품으로 공동구매 여러 번: 지난번 실패 → 새로 모집 중 (목록에는 최근 1건인 모집 중이 보임)
        Product coffee = product(living, "핸드드립 커피 세트", "coffee", ItemCondition.NEW, false);
        closeAndShip(groupBuy(coffee, "일본", 54000, 150000, 28000, 15, 40, 5, 5,
                now.minusDays(40), now.minusDays(25)), now);
        GroupBuy coffeeOpen = groupBuy(coffee, "일본", 54000, 150000, 28000, 20, 40, 10, 11,
                now.minusDays(1), now.plusDays(14));

        // 실패 (단종된 중고 상품)
        closeAndShip(groupBuy(product(living, FAILED_PRODUCT_NAME, "speaker", ItemCondition.USED, true),
                "미국", 39000, 90000, 20000, 10, 30, 3, 3, now.minusDays(20), now.minusDays(2)), now);

        // 공동구매 없는 상품 (단종 1, 판매 중 1)
        product(figure, "단종 한정 아크릴 스탠드", "stand", ItemCondition.NEW, true);
        product(living, "스테인리스 텀블러", "tumbler", ItemCondition.NEW, false);

        seedCart(figureOpen, coffeeOpen);
        log.info("[DevCatalogInitializer] 시연용 카테고리 5개(새로 {}개, 기존 {}개 재사용, 음반·미디어 포함), "
                        + "상품 11개(이미지 {}장씩), 공동구매 10건을 만들었습니다.",
                created, 5 - created, IMAGE_ORDER.size());
    }

    /**
     * 시연 상품이 하나라도 있는지. 이름이 DEMO_PRODUCT_NAMES 중 하나이고 설명이 "{이름} (시연용 상품)"이어야 시연 상품이다
     * (같은 이름의 일반 상품은 시연 상품이 아님). seed()가 한 트랜잭션이라 하나라도 있으면 전부 있다.
     */
    boolean hasDemoProducts() {
        String placeholders = String.join(",", Collections.nCopies(DEMO_PRODUCT_NAMES.size(), "?"));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "select name, description from product where name in (" + placeholders + ")",
                DEMO_PRODUCT_NAMES.toArray());
        return rows.stream().anyMatch(row -> isDemoProduct((String) row.get("name"), (String) row.get("description")));
    }

    public static boolean isDemoProduct(String name, String description) {
        return name != null && DEMO_PRODUCT_NAMES.contains(name) && (name + DEMO_DESCRIPTION_SUFFIX).equals(description);
    }

    /** 이름(앞뒤 공백 제거, 대소문자 무시)이 같은 카테고리가 있으면 그것을, 없으면 만들어 existing에 더한다 */
    private Category findOrCreateCategory(List<Category> existing, String name) {
        return existing.stream()
                .filter(category -> category.getName().strip().equalsIgnoreCase(name))
                .findFirst()
                .orElseGet(() -> {
                    Category category = categoryRepository.save(Category.create(name));
                    existing.add(category);
                    return category;
                });
    }

    /** 상품을 만들고 예시 이미지 3장을 IMAGE_ORDER 순서로 등록한다 (첫 장 ③ 사용 장면이 썸네일) */
    private Product product(Category category, String name, String imageKey, ItemCondition condition,
                            boolean discontinued) {
        Product product = Product.create(category, name, name + DEMO_DESCRIPTION_SUFFIX, null, condition);
        if (discontinued) {
            product.changeDiscontinued(true);
        }
        productRepository.save(product);
        uploadSampleImages(product, imageKey);
        return product;
    }

    /**
     * 관리자 업로드와 같은 경로(ProductImageService)로 이미지를 저장·등록한다.
     * 파일이 하나라도 없으면 그 상품은 이미지 없이 둔다. 업로드 중 예외를 잡으면 트랜잭션 전체가 롤백 표시되므로
     * 미리 파일이 있는지 확인하고, 업로드 실패는 그대로 던진다.
     */
    private void uploadSampleImages(Product product, String imageKey) {
        List<String> paths = IMAGE_ORDER.stream().map(i -> sampleImagePath(imageKey, i)).toList();
        if (!paths.stream().allMatch(ClassPathImageFile::exists)) {
            log.warn("[DevCatalogInitializer] 예시 이미지({}-1~3.jpg)가 없어 '{}' 상품은 이미지 없이 만듭니다.",
                    imageKey, product.getName());
            return;
        }
        List<MultipartFile> files = paths.stream().<MultipartFile>map(ClassPathImageFile::of).toList();
        productImageService.uploadImages(product.getId(), files);
    }

    /** 예: sampleImagePath("pot", 3) → "sample-images/pot-3.jpg" */
    public static String sampleImagePath(String imageKey, int number) {
        return SAMPLE_IMAGE_DIR + imageKey + "-" + number + ".jpg";
    }

    /**
     * 공동구매를 만들고 참여 인원·판매 수량을 시연 값으로 넣는다 (주문 없이 JDBC로 직접).
     * 1인당 최대 구매 수량은 등록 규칙의 상한 floor(한정 수량 / 목표 인원)을, 구간 배송비는 demoShippingFeeTiers를 쓴다.
     */
    private GroupBuy groupBuy(Product product, String country, int itemPrice, int totalShippingFee,
                              int soloShippingFee, int targetCount, int maxCount,
                              int participantCount, int currentCount,
                              LocalDateTime startAt, LocalDateTime endAt) {
        GroupBuy groupBuy = groupBuyRepository.saveAndFlush(GroupBuy.create(product, country, itemPrice,
                totalShippingFee, soloShippingFee, demoShippingFeeTiers(totalShippingFee, soloShippingFee),
                targetCount, maxCount, GroupBuy.maxAllowedPerMember(maxCount, targetCount), startAt, endAt));
        jdbcTemplate.update("update group_buy set participant_count = ?, current_count = ? where group_buy_id = ?",
                participantCount, currentCount, groupBuy.getId());
        entityManager.refresh(groupBuy);
        return groupBuy;
    }

    /**
     * 시연용 인원 구간 배송비: 배송비 총액을 8명 / 12명 / 20명이 나눈 값(100원 단위 올림)을 각 구간에 쓰고,
     * 개별 배송비보다 비싸지 않게 한다. 인원이 많은 구간일수록 같거나 낮다.
     * 예: 총액 190,000원 → 23,800 / 15,900 / 9,500원
     */
    static ShippingFeeTiers demoShippingFeeTiers(int totalShippingFee, int soloShippingFee) {
        return new ShippingFeeTiers(demoTierFee(totalShippingFee, 8, soloShippingFee),
                demoTierFee(totalShippingFee, 12, soloShippingFee),
                demoTierFee(totalShippingFee, ShippingFeeTiers.TIER3_MIN_PARTICIPANTS, soloShippingFee));
    }

    private static int demoTierFee(int totalShippingFee, int people, int soloShippingFee) {
        int perPerson = (totalShippingFee + people - 1) / people;
        return Math.min(soloShippingFee, (perPerson + 99) / 100 * 100);
    }

    /** 마감 처리(목표 달성이면 SUCCESS, 미달이면 FAILED) 후 배송 단계를 순서대로 바꾼다 */
    private void closeAndShip(GroupBuy groupBuy, LocalDateTime shippedAt, ShippingStatus... steps) {
        groupBuy.close();
        for (ShippingStatus step : steps) {
            groupBuy.changeShippingStatus(step, shippedAt);
        }
    }

    /** user1 장바구니 2건 (모집 중 공동구매). 회원이 없으면(DEV_USER_PASSWORD 미설정) 건너뛴다 */
    private void seedCart(GroupBuy... groupBuys) {
        memberRepository.findByEmail(CART_MEMBER_EMAIL).ifPresentOrElse(member -> {
            cartItemRepository.save(CartItem.create(member, groupBuys[0], 1));
            cartItemRepository.save(CartItem.create(member, groupBuys[1], 2));
        }, () -> log.info("[DevCatalogInitializer] {} 회원이 없어 장바구니 시연 데이터는 건너뜁니다.", CART_MEMBER_EMAIL));
    }
}
