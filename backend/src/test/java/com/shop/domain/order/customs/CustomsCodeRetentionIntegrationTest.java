package com.shop.domain.order.customs;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.payment.repository.PaymentLogRepository;
import com.shop.domain.payment.repository.PaymentRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.global.customs.CustomsCodeCipher;
import com.shop.global.customs.CustomsCodeDecryptor;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 보관 기간이 지난 개인통관고유부호만 null로 지워지는지 (CustomsCodeRetentionService).
 * 취소·실패는 바로, 결제·확정은 남은 상품의 마지막 배송 완료 + 30일. 상태·배송 시각은 JDBC로 직접 맞춘다.
 */
@SpringBootTest
@ActiveProfiles("test")
class CustomsCodeRetentionIntegrationTest {

    private static final String CODE = "P123456789012";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired CustomsCodeRetentionService retentionService;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired MemberRepository memberRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired GroupBuyRepository groupBuyRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired OrderItemRepository orderItemRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired PaymentLogRepository paymentLogRepository;
    @Autowired CustomsCodeCipher customsCodeCipher;
    @Autowired CustomsCodeDecryptor customsCodeDecryptor;
    @Autowired Clock clock;

    private Member member;
    private Product product;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        cleanUp();
        now = LocalDateTime.now(clock);
        member = memberRepository.save(Member.createUser("retention@test.com", "x", "홍길동", "보관회원", "010-1234-5678"));
        Category category = categoryRepository.save(Category.create("보관테스트"));
        product = productRepository.save(Product.create(category, "상품", "설명", "https://example.com/a.png", ItemCondition.NEW));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    void clearsOnlyExpiredCodes() {
        GroupBuy delivered31 = deliveredGroupBuy(now.minusDays(31));
        GroupBuy delivered29 = deliveredGroupBuy(now.minusDays(29));
        GroupBuy delivered40 = deliveredGroupBuy(now.minusDays(40));
        GroupBuy delivered10 = deliveredGroupBuy(now.minusDays(10));
        GroupBuy notDelivered = deliveredGroupBuy(null);

        long canceled = order(OrderStatus.CANCELED, CODE, notDelivered);
        long failed = order(OrderStatus.FAILED, CODE, notDelivered);
        long paidExpired = order(OrderStatus.PAID, CODE, delivered31);
        long confirmedExpired = order(OrderStatus.CONFIRMED, CODE, delivered31);
        long paidRecent = order(OrderStatus.PAID, CODE, delivered29);
        long paidNotDelivered = order(OrderStatus.PAID, CODE, notDelivered);
        // 남은 상품 중 마지막 배송 완료가 10일 전 → 아직 보관
        long paidMixed = order(OrderStatus.PAID, CODE, delivered40, delivered10);
        // 배송 안 된 상품은 취소됐고 남은 상품은 31일 전 배송 완료 → 삭제
        long paidCanceledItem = order(OrderStatus.PAID, CODE, delivered31, notDelivered);
        cancelItemOf(paidCanceledItem, notDelivered);
        long pending = order(OrderStatus.PENDING, CODE, notDelivered);
        long noCode = order(OrderStatus.CANCELED, null, notDelivered);

        int cleared = retentionService.purgeExpired(now);

        assertThat(cleared).isEqualTo(5);
        assertThat(rawCustomsCode(canceled)).isNull();
        assertThat(rawCustomsCode(failed)).isNull();
        assertThat(rawCustomsCode(paidExpired)).isNull();
        assertThat(rawCustomsCode(confirmedExpired)).isNull();
        assertThat(rawCustomsCode(paidCanceledItem)).isNull();
        assertThat(rawCustomsCode(paidRecent)).startsWith("v2:");
        assertThat(rawCustomsCode(paidNotDelivered)).startsWith("v2:");
        assertThat(rawCustomsCode(paidMixed)).startsWith("v2:");
        assertThat(rawCustomsCode(pending)).startsWith("v2:");
        assertThat(rawCustomsCode(noCode)).isNull();
        for (long id : new long[] {canceled, failed, paidExpired, confirmedExpired, paidCanceledItem, noCode}) {
            assertThat(rawMasked(id)).isNull();
        }
        for (long id : new long[] {paidRecent, paidNotDelivered, paidMixed, pending}) {
            assertThat(rawMasked(id)).isEqualTo("P********9012");
        }
        // 남은 주문은 그대로 읽힌다
        assertThat(orderRepository.findById(paidRecent).orElseThrow().revealCustomsCode(customsCodeDecryptor)).isEqualTo(CODE);

        // 두 번째 실행은 지울 것이 없다
        assertThat(retentionService.purgeExpired(now)).isZero();
    }

    /** 마스킹 값이 없고 v2 형식이 아닌 값도, 마스킹 값만 남은 행도 지운다 */
    @Test
    void clearsUnsupportedFormatAndMaskOnlyRows() {
        GroupBuy notDelivered = deliveredGroupBuy(null);
        long v1 = order(OrderStatus.CANCELED, CODE, notDelivered);
        jdbcTemplate.update("update orders set customs_code = 'v1:AAAA', customs_code_masked = null where order_id = ?", v1);
        long maskOnly = order(OrderStatus.CANCELED, CODE, notDelivered);
        jdbcTemplate.update("update orders set customs_code = null where order_id = ?", maskOnly);

        assertThat(retentionService.purgeExpired(now)).isEqualTo(2);
        assertThat(rawCustomsCode(v1)).isNull();
        assertThat(rawMasked(maskOnly)).isNull();
    }

    /** 삭제 전에 읽어 둔 주문을 나중에 저장해도 지운 값이 되살아나지 않는다 (updatable = false) */
    @Test
    void staleOrderUpdateDoesNotRestoreClearedCode() {
        long id = order(OrderStatus.PAID, CODE, deliveredGroupBuy(now.minusDays(31)));
        Order stale = transactionTemplate.execute(tx -> {
            Order order = orderRepository.findById(id).orElseThrow();
            order.getOrderItems().size();
            return order;
        });
        assertThat(retentionService.purgeExpired(now)).isEqualTo(1);

        ReflectionTestUtils.setField(stale, "status", OrderStatus.CONFIRMED);
        orderRepository.saveAndFlush(stale);

        assertThat(jdbcTemplate.queryForObject("select status from orders where order_id = ?", String.class, id))
                .isEqualTo("CONFIRMED");
        assertThat(rawCustomsCode(id)).isNull();
        assertThat(rawMasked(id)).isNull();
    }

    // ===== 도우미 =====

    /** 목표 달성·배송 완료된 공동구매 (deliveredAt null이면 배송 전) */
    private GroupBuy deliveredGroupBuy(LocalDateTime deliveredAt) {
        GroupBuy groupBuy = groupBuyRepository.save(GroupBuy.create(product, "미국", 10_000, 9_000, 12_000,
                ShippingFeeTiers.flat(3_000), 3, 10, GroupBuy.maxAllowedPerMember(10, 3),
                now.minusDays(60), now.minusDays(50)));
        jdbcTemplate.update("update group_buy set status = 'SUCCESS', shipping_status = ?, delivered_at = ? where group_buy_id = ?",
                deliveredAt == null ? "SHIPPING" : "DELIVERED", deliveredAt, groupBuy.getId());
        return groupBuy;
    }

    private long order(OrderStatus status, String customsCode, GroupBuy... groupBuys) {
        Long id = transactionTemplate.execute(tx -> {
            Order order = Order.create(member, "CUSTOMS-RET-" + SEQ.incrementAndGet(), "홍길동", "010-1234-5678", "주소");
            order.registerCustomsCode(customsCodeCipher.encrypt(customsCode));
            for (GroupBuy groupBuy : groupBuys) {
                order.addItem(groupBuyRepository.getReferenceById(groupBuy.getId()), 1, 0);
            }
            return orderRepository.save(order).getId();
        });
        jdbcTemplate.update("update orders set status = ? where order_id = ?", status.name(), id);
        return id;
    }

    private void cancelItemOf(long orderId, GroupBuy groupBuy) {
        jdbcTemplate.update("update order_item set status = 'CANCELED' where order_id = ? and group_buy_id = ?",
                orderId, groupBuy.getId());
    }

    private String rawCustomsCode(long orderId) {
        return jdbcTemplate.queryForObject("select customs_code from orders where order_id = ?", String.class, orderId);
    }

    private String rawMasked(long orderId) {
        return jdbcTemplate.queryForObject("select customs_code_masked from orders where order_id = ?", String.class, orderId);
    }

    private void cleanUp() {
        paymentLogRepository.deleteAllInBatch();
        paymentRepository.deleteAllInBatch();
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
