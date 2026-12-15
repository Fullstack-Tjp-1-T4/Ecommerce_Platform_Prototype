package com.shop.domain.groupbuy.autoopen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.order.dto.OrderCreateRequest;
import com.shop.domain.order.dto.OrderCreateResponse;
import com.shop.domain.order.dto.OrderItemRequest;
import com.shop.domain.order.scheduler.OrderScheduler;
import com.shop.domain.order.service.GroupBuyStatusService;
import com.shop.domain.order.service.OrderService;
import com.shop.domain.payment.client.TossPaymentResponse;
import com.shop.domain.payment.client.TossPaymentsClient;
import com.shop.domain.payment.dto.PaymentConfirmRequest;
import com.shop.domain.payment.service.PaymentCleanupService;
import com.shop.domain.payment.service.PaymentService;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.MediaFormat;
import com.shop.domain.product.entity.MediaInfo;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 자동 오픈 공동구매(#41 인원 구간 배송비)의 결제·마감·차액 환불 전체 흐름.
 * LP: 구간1(10명 미만) 12,000 / 구간2(10~19명) 12,000 / 구간3(20명 이상) 9,000 (표 한 칸 당김), 목표 10명, 한정 30개, 1인 최대 3개.
 * 실제 주문·결제 승인(토스는 Mockito)·마감·기존 환불 스케줄러(OrderScheduler, test 프로필에서는 직접 만듦)를 거친다.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "app.group-buy-auto-open.enabled=true")
class AutoOpenTierRefundIntegrationTest {

    private static final int LP_PRICE = 42_400;

    @MockitoBean
    TossPaymentsClient tossPaymentsClient;

    @Autowired GroupBuyAutoOpenService autoOpenService;
    @Autowired GroupBuyRepository groupBuyRepository;
    @Autowired GroupBuyStatusService groupBuyStatusService;
    @Autowired OrderService orderService;
    @Autowired PaymentService paymentService;
    @Autowired PaymentCleanupService paymentCleanupService;
    @Autowired ProductRepository productRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired Clock clock;

    GroupBuy groupBuy;
    int nextMember;

    @BeforeEach
    void setUp() {
        cleanUp();
        Category category = categoryRepository.save(Category.create("음반"));
        Product product = productRepository.save(Product.createExternal(category, "Artist - LP", null,
                ItemCondition.NEW, "discogs", "880001", null, new MediaInfo(MediaFormat.VINYL, 1, false, false)));
        jdbcTemplate.update("insert into external_auto_import (product_id, external_source, external_id,"
                + " origin_country, created_at) values (?, 'discogs', '880001', '일본', ?)", product.getId(),
                LocalDateTime.now(clock));
        assertThat(autoOpenService.runOnce().opened()).isEqualTo(1);
        groupBuy = groupBuyRepository.findAll().get(0);
        assertThat(groupBuy.getShippingFeeTiers().tier1()).isEqualTo(12_000);
        assertThat(groupBuy.getShippingFeeTiers().tier2()).isEqualTo(12_000);
        assertThat(groupBuy.getShippingFeeTiers().tier3()).isEqualTo(9_000);

        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong(), anyString()))
                .willAnswer(i -> toss(i.getArgument(0), i.getArgument(1), "DONE", i.<Long>getArgument(2)));
        given(tossPaymentsClient.cancel(anyString(), anyString(), any(), anyString()))
                .willAnswer(i -> toss(i.getArgument(0), null, "CANCELED", 0L));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("10명(1개씩)으로 마감: 모두 12,000원을 냈고 확정도 12,000원(구간2) → 차액 환불 없음. 거둔 배송비 120,000 = 10명 총액")
    void closeWithTen() {
        List<Integer> paid = joinMembers(10, 1);
        assertThat(paid).hasSize(10).containsOnly(12_000);
        closeAtEnd();

        assertThat(reload().getFinalShippingFee()).isEqualTo(12_000);
        assertThat(refundAmounts()).isEmpty();
        assertNoRefund();
        assertThat(collectedShipping()).isEqualTo(120_000);
    }

    @Test
    @DisplayName("19명(1개씩)으로 마감: 확정 12,000원, 차액 없음. 거둔 228,000 ≥ 20명 총액 180,000")
    void closeWithNineteen() {
        List<Integer> paid = joinMembers(19, 1);
        assertThat(paid).containsOnly(12_000);
        closeAtEnd();

        assertThat(reload().getFinalShippingFee()).isEqualTo(12_000);
        assertThat(refundAmounts()).isEmpty();
        assertNoRefund();
        assertThat(collectedShipping()).isEqualTo(228_000).isGreaterThanOrEqualTo(180_000);
    }

    @Test
    @DisplayName("20명(1개씩)으로 마감: 확정 9,000원(구간3). 12,000원 낸 19명은 3,000원씩 부분 환불. 거둔 180,000 = 20명 총액")
    void closeWithTwenty() {
        List<Integer> paid = joinMembers(20, 1);
        assertThat(paid.subList(0, 19)).containsOnly(12_000);
        assertThat(paid.get(19)).isEqualTo(9_000);
        closeAtEnd();

        assertThat(reload().getFinalShippingFee()).isEqualTo(9_000);
        assertThat(refundAmounts()).isEqualTo(Map.of(3_000L, 19));
        assertPartialCanceledAndDone();
        assertThat(collectedShipping()).isEqualTo(180_000);
    }

    @Test
    @DisplayName("30명(1개씩)이면 30번째 결제로 매진 즉시 마감(C29): 확정 9,000원. 3,000원 x 19. 거둔 270,000 ≥ 30명 총액 210,000")
    void soldOutWithThirty() {
        List<Integer> paid = joinMembers(30, 1);
        assertThat(paid.subList(19, 30)).containsOnly(9_000);

        GroupBuy closed = reload();
        assertThat(closed.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS); // 마감 시각 전에 매진으로 마감
        assertThat(closed.getFinalShippingFee()).isEqualTo(9_000);
        assertThat(refundAmounts()).isEqualTo(Map.of(3_000L, 19));
        assertPartialCanceledAndDone();
        assertThat(collectedShipping()).isEqualTo(270_000).isGreaterThanOrEqualTo(210_000);
    }

    @Test
    @DisplayName("1인 최대 3개로 10명이 3개씩 사면 10번째 결제로 매진 즉시 마감: 참여 10명 → 구간2 12,000원 확정, 차액 없음")
    void soldOutWithTenMembersBuyingThree() {
        List<Integer> paid = joinMembers(10, 3);
        assertThat(paid).containsOnly(12_000);

        GroupBuy closed = reload();
        assertThat(closed.getCurrentCount()).isEqualTo(30);
        assertThat(closed.getParticipantCount()).isEqualTo(10);
        assertThat(closed.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        assertThat(closed.getFinalShippingFee()).isEqualTo(12_000);
        assertThat(refundAmounts()).isEmpty();
        assertNoRefund();
        assertThat(collectedShipping()).isEqualTo(120_000);
    }

    @Test
    @DisplayName("목표 미달(9명) FAILED면 차액 환불이 아니라 전액 환불 (상품 + 낸 배송비 12,000원)")
    void failedIsFullRefund() {
        joinMembers(9, 1);
        closeAtEnd();

        assertThat(reload().getStatus()).isEqualTo(GroupBuyStatus.FAILED);
        assertThat(paymentService.findShippingRefundTargetIds()).isEmpty();
        assertThat(refundAmounts()).isEqualTo(Map.of((long) (LP_PRICE + 12_000), 9));
        assertThat(jdbcTemplate.queryForList("select distinct status from payment", String.class))
                .containsExactly("CANCELED");
    }

    // ---- helpers ----

    /** 회원 count명이 차례로 quantity개씩 주문·결제. 각자 낸 1인 배송비를 돌려준다 */
    private List<Integer> joinMembers(int count, int quantity) {
        List<Integer> shippingFees = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int n = ++nextMember;
            Member member = memberRepository.save(Member.createUser("m" + n + "@test.com", "encoded-password",
                    "회원" + n, "member" + n, "010-1234-5678"));
            OrderCreateResponse order = orderService.createOrder(member.getId(), new OrderCreateRequest(
                    List.of(new OrderItemRequest(groupBuy.getId(), quantity)), "홍길동", "010-1234-5678", "서울"));
            paymentService.confirm(member.getId(),
                    new PaymentConfirmRequest("pk-" + order.orderNumber(), order.orderNumber(), order.totalPrice()));
            shippingFees.add(order.totalPrice() - LP_PRICE * quantity);
        }
        return shippingFees;
    }

    private void closeAtEnd() {
        assertThat(groupBuyStatusService.close(groupBuy.getId(), groupBuy.getEndAt().plusMinutes(1))).isPresent();
    }

    /** 기존 환불 스케줄러를 한 번 돌리고, 토스 취소 금액별 횟수를 돌려준다 (그 전에는 토스 취소가 없어야 한다) */
    private Map<Long, Integer> refundAmounts() {
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
        new OrderScheduler(groupBuyStatusService, paymentService, orderService, paymentCleanupService, clock)
                .closeGroupBuysAndRefund();
        ArgumentCaptor<Long> amounts = ArgumentCaptor.forClass(Long.class);
        verify(tossPaymentsClient, org.mockito.Mockito.atLeast(0)).cancel(anyString(), anyString(), amounts.capture(),
                anyString());
        Map<Long, Integer> counts = new TreeMap<>();
        amounts.getAllValues().forEach(a -> counts.merge(a, 1, Integer::sum));
        return counts;
    }

    /** 차액 환불은 부분 취소: 주문은 PAID 그대로, 환불받은 결제는 PARTIAL_CANCELED, 다시 돌려도 대상 없음 */
    private void assertPartialCanceledAndDone() {
        assertThat(paymentService.findShippingRefundTargetIds()).isEmpty();
        assertThat(jdbcTemplate.queryForList("select distinct status from orders", String.class))
                .containsExactly("PAID");
        assertThat(jdbcTemplate.queryForList("select status from payment", String.class))
                .containsOnly("DONE", "PARTIAL_CANCELED");
    }

    /** 차액 대상이 없을 때: 환불 대상 없음, 결제는 모두 DONE */
    private void assertNoRefund() {
        assertThat(paymentService.findShippingRefundTargetIds()).isEmpty();
        assertThat(jdbcTemplate.queryForList("select distinct status from payment", String.class))
                .containsExactly("DONE");
    }

    /** 차액 환불 뒤 실제로 거둔 배송비 합 (낸 배송비 - 돌려준 배송비) */
    private long collectedShipping() {
        return jdbcTemplate.queryForObject("select coalesce(sum(shipping_fee - shipping_refund_amount), 0)"
                + " from order_item where group_buy_id = ?", Long.class, groupBuy.getId());
    }

    private GroupBuy reload() {
        return groupBuyRepository.findById(groupBuy.getId()).orElseThrow();
    }

    private static TossPaymentResponse toss(String paymentKey, String orderId, String status, Long amount) {
        OffsetDateTime now = OffsetDateTime.now();
        return "DONE".equals(status)
                ? new TossPaymentResponse(paymentKey, orderId, "음반", status, "카드", amount, amount, now, now)
                : new TossPaymentResponse(paymentKey, orderId, "음반", status, "카드", null, 0L, now, now);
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
