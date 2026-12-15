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
import java.util.List;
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
 * - category·product가 모두 비어 있을 때만 넣는다. 날짜는 서버 시작 시각 기준이라, 시연 직전에는 DB를 비우고 다시 실행한다.
 * - 회원 시드(DevUserInitializer, ApplicationRunner)가 끝난 뒤 실행되도록 ApplicationReadyEvent에서 돈다.
 *   주문·리뷰 시드(DevOrderReviewInitializer, @Order(2))보다 먼저 돈다 (@Order(1)).
 * - 참여 인원·판매 수량은 원래 결제 승인(백엔드C GroupBuyParticipationService)에서만 바뀌지만,
 *   시연 데이터는 주문 없이 JDBC로 직접 넣는다. 상태 변경은 GroupBuy의 close()·changeShippingStatus()를 그대로 쓴다.
 * - 상품 이미지는 클래스패스 sample-images/{키}-1~3.jpg(실제 사진, 600×600) 또는 .png(사진이 없거나 로고·캐릭터가
 *   보여 뺀 자리에 남긴 코드로 그린 예시 이미지, 생성기 backend/tools/SampleImageGenerator.java)를 관리자 업로드와 같은 ProductImageService로
 *   업로드 폴더에 복사해 등록한다. 자리마다 jpg가 있으면 jpg, 없으면 png를 쓴다. 첫 장이 썸네일이 된다.
 */
@Slf4j
@Component
@Profile("dev & !prod & !test")
@RequiredArgsConstructor
public class DevCatalogInitializer {

    /** 예시 이미지 위치 (src/main/resources). 상품마다 {키}-1 ~ {키}-3, 확장자는 jpg 우선·없으면 png */
    static final String SAMPLE_IMAGE_DIR = "sample-images/";
    static final List<String> SAMPLE_IMAGE_EXTENSIONS = List.of("jpg", "png");
    static final int IMAGES_PER_PRODUCT = 3;

    /** 장바구니를 넣을 시연 회원 (DevUserInitializer가 만든다) */
    static final String CART_MEMBER_EMAIL = "user1@test.com";

    /** 주문·리뷰 시드(DevOrderReviewInitializer)가 공동구매를 찾을 때 쓰는 상품명 */
    public static final String SHIPPING_PRODUCT_NAME = "시카 진정 크림";
    public static final String DELIVERED_PRODUCT_NAME = "무쇠 주물 냄비";
    public static final String FAILED_PRODUCT_NAME = "구형 블루투스 스피커";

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

    /** 시연 데이터를 넣는다. 카테고리나 상품이 하나라도 있으면 건너뛴다. (트랜잭션 안에서 호출) */
    public void seed() {
        if (categoryRepository.count() > 0 || productRepository.count() > 0) {
            log.info("[DevCatalogInitializer] 카테고리·상품이 이미 있어 시연 데이터 생성을 건너뜁니다.");
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);

        Category figure = categoryRepository.save(Category.create("피규어·굿즈"));
        Category fashion = categoryRepository.save(Category.create("패션"));
        Category beauty = categoryRepository.save(Category.create("뷰티"));
        Category living = categoryRepository.save(Category.create("리빙·가전"));
        // 외부 상품(Discogs) 가져오기 시연용 빈 카테고리. 운영에서는 관리자 API(POST /api/admin/categories)로 만든다
        categoryRepository.save(Category.create("음반·미디어"));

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
        log.info("[DevCatalogInitializer] 시연용 카테고리 5개(음반·미디어 포함), 상품 11개(이미지 {}장씩), 공동구매 10건을 만들었습니다.",
                IMAGES_PER_PRODUCT);
    }

    /** 상품을 만들고 예시 이미지 3장을 등록한다 (첫 장이 썸네일) */
    private Product product(Category category, String name, String imageKey, ItemCondition condition,
                            boolean discontinued) {
        Product product = Product.create(category, name, name + " (시연용 상품)", null, condition);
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
        List<String> paths = new ArrayList<>();
        for (int i = 1; i <= IMAGES_PER_PRODUCT; i++) {
            String base = SAMPLE_IMAGE_DIR + imageKey + "-" + i + ".";
            SAMPLE_IMAGE_EXTENSIONS.stream()
                    .map(extension -> base + extension)
                    .filter(ClassPathImageFile::exists)
                    .findFirst()
                    .ifPresent(paths::add);
        }
        if (paths.size() < IMAGES_PER_PRODUCT) {
            log.warn("[DevCatalogInitializer] 예시 이미지({}-1~{}.jpg/png)가 없어 '{}' 상품은 이미지 없이 만듭니다.",
                    imageKey, IMAGES_PER_PRODUCT, product.getName());
            return;
        }
        List<MultipartFile> files = paths.stream().<MultipartFile>map(ClassPathImageFile::of).toList();
        productImageService.uploadImages(product.getId(), files);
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
