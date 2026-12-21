package com.shop.domain.review.service;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.payment.entity.Payment;
import com.shop.domain.payment.repository.PaymentRepository;
import com.shop.domain.product.service.DevCatalogInitializer;
import com.shop.domain.review.dto.ReviewCreateRequest;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * dev 프로필 시연용 주문·결제·리뷰 데이터 (백엔드C 시연 데이터, 백엔드B가 이어받음).
 * - 카탈로그 시드(DevCatalogInitializer, @Order(1)) 다음에 돈다. 시연 주문이 아직 없고, user1~3과 시연 공동구매가 있을 때만 넣는다.
 *   다른 주문이 있어도 넣는다. 시연 주문 = 주문 번호가 "ORD{시각}-DEMO{4자리}"인 주문 (DEMO_ORDER_NUMBER_PATTERN).
 *   리뷰는 시연 주문에만 다므로, 시연 주문이 있으면 리뷰도 다시 만들지 않는다.
 * - 주문은 Order·Payment 엔티티의 공개 메서드로 상태를 만든다 (order·payment 패키지는 수정하지 않음).
 *   참여·결제 서비스를 거치지 않으므로 공동구매 참여 인원·판매 수량은 카탈로그 시드 숫자 그대로다.
 *   결제 키는 가짜 값(DEV-SEED-…)이라 토스에 요청이 가지 않는다.
 * - 리뷰는 ReviewService로 등록해 구매 확정 확인과 상품 평균 평점·리뷰 수 갱신을 실제와 같게 한다.
 */
@Slf4j
@Component
@Profile("dev & !prod & !test")
@RequiredArgsConstructor
public class DevOrderReviewInitializer {

    static final String[] MEMBER_EMAILS = {"user1@test.com", "user2@test.com", "user3@test.com"};
    static final String PAYMENT_KEY_PREFIX = "DEV-SEED-";
    static final String PAYMENT_METHOD = "카드";
    static final String ADDRESS = "서울특별시 중구 세종대로 110 (시연용 주소)";
    /** 시연 주문 번호를 찾는 LIKE 패턴 (paidOrder의 "ORD" + 시각 + "-DEMO" + 4자리) */
    static final String DEMO_ORDER_NUMBER_PATTERN = "ORD%-DEMO%";

    private static final DateTimeFormatter ORDER_NUMBER_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final MemberRepository memberRepository;
    private final GroupBuyRepository groupBuyRepository;
    private final ReviewService reviewService;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    @EventListener(ApplicationReadyEvent.class)
    @org.springframework.core.annotation.Order(2) // 주문 엔티티 Order와 이름이 같아 전체 이름으로 쓴다
    @Transactional
    public void onApplicationReady() {
        seed();
    }

    /** 시연 주문 5건과 리뷰 2건을 넣는다. 조건이 안 맞으면 이유를 남기고 건너뛴다. (트랜잭션 안에서 호출) */
    public void seed() {
        if (hasDemoOrders()) {
            log.info("[DevOrderReviewInitializer] 시연 주문이 이미 있어 시연 주문·리뷰 생성을 건너뜁니다.");
            return;
        }
        List<Member> members = new ArrayList<>();
        for (String email : MEMBER_EMAILS) {
            Optional<Member> member = memberRepository.findByEmail(email);
            if (member.isEmpty()) {
                log.info("[DevOrderReviewInitializer] {} 회원이 없어(DEV_USER_PASSWORD 미설정) 시연 주문·리뷰 생성을 건너뜁니다.",
                        email);
                return;
            }
            members.add(member.get());
        }
        GroupBuy shipping = findDemoGroupBuy(DevCatalogInitializer.SHIPPING_PRODUCT_NAME);
        GroupBuy delivered = findDemoGroupBuy(DevCatalogInitializer.DELIVERED_PRODUCT_NAME);
        GroupBuy failed = findDemoGroupBuy(DevCatalogInitializer.FAILED_PRODUCT_NAME);
        if (!isState(shipping, GroupBuyStatus.SUCCESS, ShippingStatus.SHIPPING)
                || !isState(delivered, GroupBuyStatus.SUCCESS, ShippingStatus.DELIVERED)
                || !isState(failed, GroupBuyStatus.FAILED, ShippingStatus.NONE)) {
            log.info("[DevOrderReviewInitializer] 시연 공동구매(배송 중·배송 완료·실패)가 없거나 상태가 달라 시연 주문·리뷰 생성을 건너뜁니다.");
            return;
        }
        Member user1 = members.get(0);
        Member user2 = members.get(1);
        Member user3 = members.get(2);
        LocalDateTime now = LocalDateTime.now(clock);

        // 배송 중: user1 결제 완료
        paidOrder(1, user1, shipping, shipping.getStartAt().plusDays(1));
        // 배송 완료: user1·user3 구매 확정(리뷰 작성), user2 확정 전(구매 확정 버튼 시연)
        Order user1Delivered = paidOrder(2, user1, delivered, delivered.getStartAt().plusDays(1));
        user1Delivered.confirmPurchase(now.minusDays(2));
        paidOrder(3, user2, delivered, delivered.getStartAt().plusDays(2));
        Order user3Delivered = paidOrder(4, user3, delivered, delivered.getStartAt().plusDays(3));
        user3Delivered.confirmPurchase(now.minusDays(1));
        // 실패: user3 결제 후 공동구매 실패로 전액 환불
        Order refunded = paidOrder(5, user3, failed, failed.getStartAt().plusDays(1));
        refunded.cancelItem(refunded.getOrderItems().get(0));
        paymentRepository.findByOrderId(refunded.getId()).orElseThrow().cancel(0, failed.getEndAt());
        orderRepository.flush();

        review(user1, user1Delivered, 5, "혼자 샀으면 배송비만 6만 원이었는데 2만 원에 받았어요. 냄비도 묵직하고 좋아요.");
        review(user3, user3Delivered, 4, "배송은 조금 걸렸지만 배송비를 나눠 내서 만족해요.");
        log.info("[DevOrderReviewInitializer] 시연용 주문 5건(결제 완료 2, 구매 확정 2, 환불 1)과 리뷰 2건을 만들었습니다.");
    }

    /** 시연 주문이 하나라도 있는지 (한 트랜잭션으로 넣으므로 하나라도 있으면 5건 모두 있다) */
    boolean hasDemoOrders() {
        Long count = jdbcTemplate.queryForObject("select count(*) from orders where order_number like ?", Long.class,
                DEMO_ORDER_NUMBER_PATTERN);
        return count != null && count > 0;
    }

    private GroupBuy findDemoGroupBuy(String productName) {
        return groupBuyRepository.findFirstByProductNameOrderByIdDesc(productName).orElse(null);
    }

    private static boolean isState(GroupBuy groupBuy, GroupBuyStatus status, ShippingStatus shippingStatus) {
        return groupBuy != null && groupBuy.getStatus() == status && groupBuy.getShippingStatus() == shippingStatus;
    }

    /** 결제 완료(PAID) 주문 1건 (공동구매 1개, 수량 1). 주문 시각은 공동구매 모집 기간 안의 orderedAt으로 맞춘다 */
    private Order paidOrder(int seq, Member member, GroupBuy groupBuy, LocalDateTime orderedAt) {
        String orderNumber = "ORD" + orderedAt.format(ORDER_NUMBER_TIME) + "-DEMO" + String.format("%04d", seq);
        Order order = Order.create(member, orderNumber, member.getName(), String.format("010-0000-%04d", seq), ADDRESS);
        order.addItem(groupBuy, 1);
        order.markPaid();
        orderRepository.saveAndFlush(order);
        paymentRepository.save(Payment.approve(order, PAYMENT_KEY_PREFIX + orderNumber, order.getTotalPrice(),
                PAYMENT_METHOD, orderedAt.plusMinutes(1)));
        // 생성 시각은 저장할 때 자동으로 지금이 들어가므로, 공동구매 기간 안으로 바꾼다 (주문 엔티티는 수정하지 않음)
        jdbcTemplate.update("update orders set created_at = ? where order_id = ?",
                Timestamp.valueOf(orderedAt), order.getId());
        return order;
    }

    private void review(Member member, Order order, int rating, String content) {
        Long orderItemId = order.getOrderItems().get(0).getId();
        Long productId = order.getOrderItems().get(0).getGroupBuy().getProduct().getId();
        reviewService.createReview(member.getId(), new ReviewCreateRequest(orderItemId, productId, rating, content));
    }
}
