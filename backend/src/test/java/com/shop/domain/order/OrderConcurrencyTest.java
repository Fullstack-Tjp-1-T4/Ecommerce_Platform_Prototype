package com.shop.domain.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.shop.domain.cart.repository.CartItemRepository;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.order.dto.OrderCreateRequest;
import com.shop.domain.order.dto.OrderCreateResponse;
import com.shop.domain.order.dto.OrderItemRequest;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.order.exception.OrderErrorCode;
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.order.service.GroupBuyStatusService;
import com.shop.domain.order.service.OrderService;
import com.shop.domain.payment.client.TossPaymentResponse;
import com.shop.domain.payment.client.TossPaymentsClient;
import com.shop.domain.payment.dto.PaymentConfirmRequest;
import com.shop.domain.payment.entity.PaymentStatus;
import com.shop.domain.payment.exception.PaymentErrorCode;
import com.shop.domain.payment.repository.PaymentLogRepository;
import com.shop.domain.payment.repository.PaymentRepository;
import com.shop.domain.payment.service.PaymentService;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.global.exception.CustomException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ActiveProfilesResolver;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 동시 결제 테스트 (백엔드C). 여러 요청이 한꺼번에 결제 승인을 해도
 * 한정 수량(max_count)을 넘지 않고, 같은 회원은 참여 인원에 한 번만 세는지 확인한다.
 * <p>
 * 기본은 이 테스트 전용 H2 DB에서 돈다. 환경 변수 MYSQL_TEST=true를 주면 로컬 MySQL의 shop_test DB에서 돈다.
 * (계정은 backend/.env의 DB_USERNAME·DB_PASSWORD, 설정은 application-mysql-test.yml)
 */
@SpringBootTest
@ActiveProfiles(resolver = OrderConcurrencyTest.Profiles.class)
class OrderConcurrencyTest {

    private static final int ITEM_PRICE = 10_000;
    private static final int TOTAL_SHIPPING_FEE = 9_000;

    /** MYSQL_TEST=true면 mysql-test 프로필을 더한다 (뒤에 오는 프로필 설정이 H2 설정을 덮어쓴다) */
    static class Profiles implements ActiveProfilesResolver {
        @Override
        public String[] resolve(Class<?> testClass) {
            return useMySql() ? new String[] {"test", "mysql-test"} : new String[] {"test"};
        }
    }

    private static boolean useMySql() {
        return "true".equalsIgnoreCase(System.getenv("MYSQL_TEST"));
    }

    /**
     * H2는 잠금 대기 시간이 기본 1초라, 요청 20개가 같은 공동구매 행 앞에 줄을 서면 모자랄 수 있다.
     * 그래서 잠금 대기를 10초로 늘린 전용 H2 DB를 쓴다. (다른 테스트가 쓰는 testdb와도 섞이지 않는다)
     * 커넥션 풀은 동시 요청 수보다 크게 잡아, 요청이 풀 앞이 아니라 DB 잠금 앞에서 경쟁하게 한다.
     */
    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        if (!useMySql()) {
            registry.add("spring.datasource.url", () -> "jdbc:h2:mem:concurrency;MODE=MySQL;DATABASE_TO_LOWER=TRUE;"
                    + "DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");
        }
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> 25);
    }

    @MockitoBean
    TossPaymentsClient tossPaymentsClient;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    GroupBuyRepository groupBuyRepository;

    @Autowired
    CartItemRepository cartItemRepository;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    OrderItemRepository orderItemRepository;

    @Autowired
    PaymentRepository paymentRepository;

    @Autowired
    PaymentLogRepository paymentLogRepository;

    @Autowired
    OrderService orderService;

    @Autowired
    PaymentService paymentService;

    @Autowired
    GroupBuyStatusService groupBuyStatusService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    /** 서비스와 같은 공통 시계(ClockConfig). 테스트 데이터의 시각도 이 시계 기준으로 만든다. */
    @Autowired
    Clock clock;

    private Product product;
    private String encodedPassword;

    @BeforeEach
    void setUp() {
        cleanUp();
        Category category = categoryRepository.save(Category.create("동시성테스트"));
        product = productRepository.save(
                Product.create(category, "에어팟 맥스", "설명", "https://example.com/airpods.png", ItemCondition.NEW));
        encodedPassword = passwordEncoder.encode("password123");
        // 토스는 항상 승인 성공을 돌려준다 (실제 결제 요청은 나가지 않음)
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong(), anyString()))
                .willAnswer(invocation -> tossDone(invocation.getArgument(0), invocation.getArgument(1),
                        invocation.<Long>getArgument(2)));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("20명이 한정 수량 10개에 동시에 결제하면 10명만 PAID, 다 팔리는 순간 마감(C29)되어 10명은 GROUP_BUY_004로 FAILED. 수량·인원은 10을 넘지 않는다")
    void limitedQuantityIsNeverExceeded() throws Exception {
        GroupBuy groupBuy = openGroupBuy(5, 10);
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Member member = member("buyer" + i);
            tasks.add(confirmTask(member, createOrder(member, groupBuy, 1)));
        }

        List<Object> outcomes = runAtOnce(tasks);

        assertThat(outcomes).filteredOn("OK"::equals).hasSize(10);
        assertThat(outcomes).filteredOn(GroupBuyErrorCode.NOT_PURCHASABLE::equals).hasSize(10);
        GroupBuy result = reload(groupBuy);
        assertThat(result.getCurrentCount()).isEqualTo(10);
        assertThat(result.getParticipantCount()).isEqualTo(10);
        assertThat(result.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        assertThat(countOrders(OrderStatus.PAID)).isEqualTo(10);
        assertThat(countOrders(OrderStatus.FAILED)).isEqualTo(10);
        assertThat(paymentRepository.count()).isEqualTo(10);
        // 수량이 모자란 요청은 토스를 부르기 전에 막히므로 승인은 10번, 보상 취소는 0번
        verify(tossPaymentsClient, times(10)).confirm(anyString(), anyString(), anyLong(), anyString());
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("같은 회원이 주문 5개를 동시에 결제해도 참여 인원은 1명, 판매 수량은 5개")
    void sameMemberIsCountedOnce() throws Exception {
        GroupBuy groupBuy = openGroupBuy(2, 10); // 1인 최대 5개
        Member member = member("buyer");
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            tasks.add(confirmTask(member, createOrder(member, groupBuy, 1)));
        }

        List<Object> outcomes = runAtOnce(tasks);

        assertThat(outcomes).hasSize(5).containsOnly("OK");
        GroupBuy result = reload(groupBuy);
        assertThat(result.getCurrentCount()).isEqualTo(5);
        assertThat(result.getParticipantCount()).isEqualTo(1);
        assertThat(countOrders(OrderStatus.PAID)).isEqualTo(5);
    }

    @Test
    @DisplayName("L13. 같은 회원이 1인 최대 2개인 공동구매에 1개짜리 주문 5건을 동시에 결제하면 2건만 PAID, "
            + "3건은 GROUP_BUY_007 (토스 승인 2번)")
    void perMemberLimitUnderConcurrentConfirms() throws Exception {
        GroupBuy groupBuy = openGroupBuy(5, 10); // 1인 최대 floor(10 / 5) = 2개
        Member member = member("buyer");
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            tasks.add(confirmTask(member, createOrder(member, groupBuy, 1)));
        }

        List<Object> outcomes = runAtOnce(tasks);

        assertThat(outcomes).filteredOn("OK"::equals).hasSize(2);
        assertThat(outcomes).filteredOn(GroupBuyErrorCode.PER_MEMBER_LIMIT_EXCEEDED::equals).hasSize(3);
        GroupBuy result = reload(groupBuy);
        assertThat(result.getCurrentCount()).isEqualTo(2);
        assertThat(result.getParticipantCount()).isEqualTo(1);
        assertThat(result.getStatus()).isEqualTo(GroupBuyStatus.OPEN);
        assertThat(countOrders(OrderStatus.PAID)).isEqualTo(2);
        assertThat(countOrders(OrderStatus.FAILED)).isEqualTo(3);
        verify(tossPaymentsClient, times(2)).confirm(anyString(), anyString(), anyLong(), anyString());
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("S15. 구간 경계 직전(8명)에 새 회원 3명이 동시에 결제해도 모두 승인되고(구간은 내려가기만 함) 인원 11명, "
            + "마감 확정 배송비 10~19명 구간, 더 낸 3명에게 차액만 환불")
    void tierBoundaryUnderConcurrentConfirms() throws Exception {
        LocalDateTime now = LocalDateTime.now(clock);
        GroupBuy groupBuy = groupBuyRepository.save(GroupBuy.create(product, "미국", ITEM_PRICE, TOTAL_SHIPPING_FEE,
                12_000, new ShippingFeeTiers(12_000, 9_000, 6_000), 2, 100, 50, now.minusDays(1), now.plusDays(1)));
        jdbcTemplate.update("update group_buy set participant_count = 8 where group_buy_id = ?", groupBuy.getId());
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Member member = member("tier" + i);
            OrderCreateResponse order = createOrder(member, groupBuy, 1);
            assertThat(order.totalPrice()).isEqualTo(ITEM_PRICE + 12_000); // 주문할 때 9번째 기준
            tasks.add(confirmTask(member, order));
        }

        List<Object> outcomes = runAtOnce(tasks);

        assertThat(outcomes).containsOnly("OK");
        assertThat(reload(groupBuy).getParticipantCount()).isEqualTo(11);
        assertThat(groupBuyStatusService.close(groupBuy.getId(), now.plusDays(2))).contains(GroupBuyStatus.SUCCESS);
        assertThat(reload(groupBuy).getFinalShippingFee()).isEqualTo(9_000);

        List<Long> targets = paymentService.findShippingRefundTargetIds();
        assertThat(targets).hasSize(3);
        for (Long itemId : targets) {
            assertThat(paymentService.refundShippingDifference(itemId, now.plusDays(2))).isTrue();
        }
        assertThat(paymentService.findShippingRefundTargetIds()).isEmpty();
        verify(tossPaymentsClient, times(3)).cancel(anyString(), anyString(), eq(3_000L), anyString());
    }

    @Test
    @DisplayName("S15-2. 기존 참여자 8명이 실제로 1구간(12,000원)으로 결제한 뒤 새 회원 3명이 동시에 결제하면, "
            + "마감 확정 9,000원으로 11명 모두 3,000원씩 차액 환불 (기존 참여자 포함)")
    void allParticipantsGetShippingRefund() throws Exception {
        LocalDateTime now = LocalDateTime.now(clock);
        GroupBuy groupBuy = groupBuyRepository.save(GroupBuy.create(product, "미국", ITEM_PRICE, TOTAL_SHIPPING_FEE,
                12_000, new ShippingFeeTiers(12_000, 9_000, 6_000), 2, 100, 50, now.minusDays(1), now.plusDays(1)));
        for (int i = 0; i < 8; i++) { // 1~8번째 참여자: 모두 10명 미만 구간
            Member early = member("early" + i);
            OrderCreateResponse order = createOrder(early, groupBuy, 1);
            assertThat(order.totalPrice()).isEqualTo(ITEM_PRICE + 12_000);
            assertThat(confirmTask(early, order).call()).isEqualTo("OK");
        }
        assertThat(reload(groupBuy).getParticipantCount()).isEqualTo(8);
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Member member = member("late" + i);
            OrderCreateResponse order = createOrder(member, groupBuy, 1); // 9번째 기준이라 12,000원
            assertThat(order.totalPrice()).isEqualTo(ITEM_PRICE + 12_000);
            tasks.add(confirmTask(member, order));
        }

        List<Object> outcomes = runAtOnce(tasks);

        assertThat(outcomes).containsOnly("OK");
        assertThat(reload(groupBuy).getParticipantCount()).isEqualTo(11);
        assertThat(groupBuyStatusService.close(groupBuy.getId(), now.plusDays(2))).contains(GroupBuyStatus.SUCCESS);
        assertThat(reload(groupBuy).getFinalShippingFee()).isEqualTo(9_000);

        List<Long> targets = paymentService.findShippingRefundTargetIds();
        assertThat(targets).hasSize(11);
        for (Long itemId : targets) {
            assertThat(paymentService.refundShippingDifference(itemId, now.plusDays(2))).isTrue();
        }
        assertThat(paymentService.findShippingRefundTargetIds()).isEmpty();
        assertThat(orderItemRepository.findAll()).hasSize(11)
                .allSatisfy(item -> assertThat(item.getShippingRefundAmount()).isEqualTo(3_000));
        assertThat(paymentRepository.findAll()).hasSize(11)
                .allSatisfy(payment -> assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PARTIAL_CANCELED));
        assertThat(countOrders(OrderStatus.PAID)).isEqualTo(11);
        verify(tossPaymentsClient, times(11)).cancel(anyString(), anyString(), eq(3_000L), anyString());
    }

    @Test
    @DisplayName("회원 6명이 2개씩(12건) 동시에 결제하면 한정 수량 10개까지만 팔리고, 인원은 결제에 성공한 회원 수와 같다")
    void mixedMembersAndOrders() throws Exception {
        GroupBuy groupBuy = openGroupBuy(3, 10);
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Member member = member("buyer" + i);
            tasks.add(confirmTask(member, createOrder(member, groupBuy, 1)));
            tasks.add(confirmTask(member, createOrder(member, groupBuy, 1)));
        }

        List<Object> outcomes = runAtOnce(tasks);

        assertThat(outcomes).filteredOn("OK"::equals).hasSize(10);
        assertThat(outcomes).filteredOn(GroupBuyErrorCode.NOT_PURCHASABLE::equals).hasSize(2); // 다 팔려 마감된 뒤 (C29)
        GroupBuy result = reload(groupBuy);
        assertThat(result.getCurrentCount()).isEqualTo(10);
        assertThat(result.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        // 작업 i는 회원 i / 2의 주문이다. 실패 2건이 한 회원에 몰리면 5명, 갈리면 6명이 참여한 것
        long paidMembers = IntStream.range(0, outcomes.size())
                .filter(i -> "OK".equals(outcomes.get(i)))
                .map(i -> i / 2)
                .distinct()
                .count();
        assertThat(result.getParticipantCount()).isEqualTo((int) paidMembers);
    }

    @Test
    @DisplayName("같은 paymentKey로 승인 요청 5건이 동시에 와도(새로고침·중복 클릭) 토스 승인은 1번, 결제 1건, 모두 같은 결과(200)")
    void sameKeyConfirmedOnce() throws Exception {
        GroupBuy groupBuy = openGroupBuy(3, 10);
        Member member = member("buyer");
        OrderCreateResponse order = createOrder(member, groupBuy, 1);
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            tasks.add(confirmTask(member, order));
        }

        List<Object> outcomes = runAtOnce(tasks);

        assertThat(outcomes).hasSize(5).containsOnly("OK");
        verify(tossPaymentsClient, times(1)).confirm(anyString(), anyString(), anyLong(), anyString());
        assertThat(paymentRepository.count()).isEqualTo(1);
        assertThat(reload(groupBuy).getCurrentCount()).isEqualTo(1);
        assertThat(countOrders(OrderStatus.PAID)).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 주문에 취소와 승인이 동시에 와도 결과가 둘 중 하나로 맞는다: 승인 먼저면 승인 후 전액 환불, 취소 먼저면 토스 승인 없이 409 PAYMENT_002")
    void cancelAndConfirmAtOnce() throws Exception {
        given(tossPaymentsClient.cancel(anyString(), anyString(), any(), anyString()))
                .willAnswer(invocation -> tossCanceled(invocation.getArgument(0)));
        GroupBuy groupBuy = openGroupBuy(3, 10);
        int pairs = 5;
        List<Callable<Object>> tasks = new ArrayList<>();
        List<OrderCreateResponse> orders = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            Member member = member("buyer" + i);
            OrderCreateResponse order = createOrder(member, groupBuy, 1);
            orders.add(order);
            tasks.add(confirmTask(member, order));
            tasks.add(cancelTask(member, order));
        }

        List<Object> outcomes = runAtOnce(tasks);

        int confirmed = 0;
        for (int i = 0; i < pairs; i++) {
            Object confirmOutcome = outcomes.get(i * 2);
            assertThat(outcomes.get(i * 2 + 1)).isEqualTo("CANCELED"); // 취소는 언제나 성공 (PENDING 취소 또는 결제 후 환불)
            Order saved = orderRepository.findById(orders.get(i).orderId()).orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(OrderStatus.CANCELED);
            if ("OK".equals(confirmOutcome)) {
                confirmed++;
                assertThat(paymentRepository.findByOrderId(saved.getId()).orElseThrow().getStatus())
                        .isEqualTo(PaymentStatus.CANCELED);
            } else {
                assertThat(confirmOutcome).isEqualTo(PaymentErrorCode.ALREADY_PROCESSED);
                assertThat(paymentRepository.findByOrderId(saved.getId())).isEmpty();
            }
        }
        // 승인된 만큼만 토스 승인·환불이 1번씩 불렸고, 판매 수량·인원은 모두 되돌려졌다
        verify(tossPaymentsClient, times(confirmed)).confirm(anyString(), anyString(), anyLong(), anyString());
        verify(tossPaymentsClient, times(confirmed)).cancel(anyString(), anyString(), any(), anyString());
        GroupBuy result = reload(groupBuy);
        assertThat(result.getCurrentCount()).isZero();
        assertThat(result.getParticipantCount()).isZero();
    }

    @Test
    @DisplayName("C29-9. 남은 수량 1개에 5명이 동시에 결제하면 1명만 PAID, 그 승인에서 바로 마감, 나머지는 GROUP_BUY_004(토스 승인 1번)")
    void lastQuantityRaceClosesOnce() throws Exception {
        GroupBuy groupBuy = openGroupBuy(1, 1);
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Member member = member("buyer" + i);
            tasks.add(confirmTask(member, createOrder(member, groupBuy, 1)));
        }

        List<Object> outcomes = runAtOnce(tasks);

        assertThat(outcomes).filteredOn("OK"::equals).hasSize(1);
        assertThat(outcomes).filteredOn(GroupBuyErrorCode.NOT_PURCHASABLE::equals).hasSize(4);
        GroupBuy result = reload(groupBuy);
        assertThat(result.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        assertThat(result.getCurrentCount()).isEqualTo(1);
        assertThat(result.getParticipantCount()).isEqualTo(1);
        assertThat(countOrders(OrderStatus.PAID)).isEqualTo(1);
        assertThat(countOrders(OrderStatus.FAILED)).isEqualTo(4);
        verify(tossPaymentsClient, times(1)).confirm(anyString(), anyString(), anyLong(), anyString());
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("C29-10. 마지막 수량 승인과 다른 회원의 참여 취소가 동시에 와도 둘 중 하나로 맞는다: "
            + "승인 먼저면 매진 마감(SUCCESS)·취소 ORDER_005, 취소 먼저면 환불 후 승인(수량 남아 OPEN)")
    void lastQuantityConfirmAndCancelAtOnce() throws Exception {
        given(tossPaymentsClient.cancel(anyString(), anyString(), any(), anyString()))
                .willAnswer(invocation -> tossCanceled(invocation.getArgument(0)));
        int pairs = 5;
        List<GroupBuy> groupBuys = new ArrayList<>();
        List<OrderCreateResponse> paidOrders = new ArrayList<>();
        List<OrderCreateResponse> lastOrders = new ArrayList<>();
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            GroupBuy groupBuy = openGroupBuy(2, 4); // 목표 2명, 한정 4개, 1인 최대 2개
            Member early = member("early" + i);
            OrderCreateResponse paid = createOrder(early, groupBuy, 2);
            assertThat(confirmTask(early, paid).call()).isEqualTo("OK"); // 2개 판매, 1명
            Member last = member("last" + i);
            OrderCreateResponse lastOrder = createOrder(last, groupBuy, 2); // 결제하면 다 팔린다
            groupBuys.add(groupBuy);
            paidOrders.add(paid);
            lastOrders.add(lastOrder);
            tasks.add(confirmTask(last, lastOrder));
            tasks.add(cancelTask(early, paid));
        }

        List<Object> outcomes = runAtOnce(tasks);

        int canceled = 0;
        for (int i = 0; i < pairs; i++) {
            assertThat(outcomes.get(i * 2)).isEqualTo("OK"); // 마지막 수량 승인은 어느 쪽이든 성공
            GroupBuy result = reload(groupBuys.get(i));
            OrderStatus earlyStatus = orderRepository.findById(paidOrders.get(i).orderId()).orElseThrow().getStatus();
            assertThat(orderRepository.findById(lastOrders.get(i).orderId()).orElseThrow().getStatus())
                    .isEqualTo(OrderStatus.PAID);
            if ("CANCELED".equals(outcomes.get(i * 2 + 1))) { // 취소 먼저: 2개 되돌린 뒤 2개 판매 → 남은 2개, 모집 중
                canceled++;
                assertThat(earlyStatus).isEqualTo(OrderStatus.CANCELED);
                assertThat(result.getStatus()).isEqualTo(GroupBuyStatus.OPEN);
                assertThat(result.getCurrentCount()).isEqualTo(2);
                assertThat(result.getParticipantCount()).isEqualTo(1);
            } else { // 승인 먼저: 다 팔려 바로 마감 → 마감 뒤 취소는 막힌다
                assertThat(outcomes.get(i * 2 + 1)).isEqualTo(OrderErrorCode.NOT_CANCELABLE);
                assertThat(earlyStatus).isEqualTo(OrderStatus.PAID);
                assertThat(result.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
                assertThat(result.getCurrentCount()).isEqualTo(4);
                assertThat(result.getParticipantCount()).isEqualTo(2);
            }
        }
        verify(tossPaymentsClient, times(pairs * 2)).confirm(anyString(), anyString(), anyLong(), anyString());
        verify(tossPaymentsClient, times(canceled)).cancel(anyString(), anyString(), any(), anyString());
    }

    // ===== 도우미 =====

    /** 모든 작업을 스레드에 올려 두고 한 번에 출발시킨다. 결과는 성공이면 "OK", 비즈니스 예외면 그 ErrorCode */
    private List<Object> runAtOnce(List<Callable<Object>> tasks) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> task : tasks) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return task.call();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Object> outcomes = new ArrayList<>();
            for (Future<Object> future : futures) {
                outcomes.add(future.get(60, TimeUnit.SECONDS)); // 예상 밖 예외(잠금 시간 초과 등)는 여기서 테스트 실패로 드러난다
            }
            return outcomes;
        } finally {
            executor.shutdownNow();
        }
    }

    private Callable<Object> confirmTask(Member member, OrderCreateResponse order) {
        PaymentConfirmRequest request = new PaymentConfirmRequest("pk-" + order.orderNumber(), order.orderNumber(),
                order.totalPrice());
        return () -> {
            try {
                paymentService.confirm(member.getId(), request);
                return "OK";
            } catch (CustomException e) {
                return e.getErrorCode();
            }
        };
    }

    private Callable<Object> cancelTask(Member member, OrderCreateResponse order) {
        return () -> {
            try {
                orderService.cancelOrder(member.getId(), order.orderId(), null);
                return "CANCELED";
            } catch (CustomException e) {
                return e.getErrorCode();
            }
        };
    }

    private OrderCreateResponse createOrder(Member member, GroupBuy groupBuy, int quantity) {
        return orderService.createOrder(member.getId(), new OrderCreateRequest(
                List.of(new OrderItemRequest(groupBuy.getId(), quantity)),
                "홍길동", "010-1234-5678", "서울특별시 중구 세종대로 110"));
    }

    private Member member(String nickname) {
        return memberRepository.save(Member.createUser(nickname + "@test.com", encodedPassword, "홍길동", nickname,
                "010-1234-5678"));
    }

    private GroupBuy openGroupBuy(int targetCount, int maxCount) {
        LocalDateTime now = LocalDateTime.now(clock);
        return groupBuyRepository.save(GroupBuy.create(product, "미국", ITEM_PRICE, TOTAL_SHIPPING_FEE, 12_000,
                ShippingFeeTiers.flat((TOTAL_SHIPPING_FEE + targetCount - 1) / targetCount),
                targetCount, maxCount, GroupBuy.maxAllowedPerMember(maxCount, targetCount),
                now.minusDays(1), now.plusDays(1)));
    }

    private GroupBuy reload(GroupBuy groupBuy) {
        return groupBuyRepository.findById(groupBuy.getId()).orElseThrow();
    }

    private long countOrders(OrderStatus status) {
        return orderRepository.findAll().stream().map(Order::getStatus).filter(status::equals).count();
    }

    private void cleanUp() {
        paymentLogRepository.deleteAllInBatch();
        paymentRepository.deleteAllInBatch();
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        cartItemRepository.deleteAllInBatch();
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    private static TossPaymentResponse tossCanceled(String paymentKey) {
        OffsetDateTime now = OffsetDateTime.now();
        return new TossPaymentResponse(paymentKey, null, "에어팟 맥스", "CANCELED", "카드", null, 0L, now, now);
    }

    private static TossPaymentResponse tossDone(String paymentKey, String orderId, long amount) {
        OffsetDateTime now = OffsetDateTime.now();
        return new TossPaymentResponse(paymentKey, orderId, "에어팟 맥스", "DONE", "카드", amount, amount, now, now);
    }
}
