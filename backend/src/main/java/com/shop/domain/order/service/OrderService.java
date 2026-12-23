package com.shop.domain.order.service;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.groupbuy.service.GroupBuyService;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.service.MemberService;
import com.shop.domain.order.customs.CustomsCodePolicy;
import com.shop.domain.order.dto.OrderCreateRequest;
import com.shop.domain.order.dto.OrderCreateResponse;
import com.shop.domain.order.dto.OrderDetailResponse;
import com.shop.domain.order.dto.OrderItemRequest;
import com.shop.domain.order.dto.OrderSummaryResponse;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderItem;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.order.exception.OrderErrorCode;
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.payment.entity.Payment;
import com.shop.domain.payment.entity.PaymentEvent;
import com.shop.domain.payment.exception.RefundFailedException;
import com.shop.domain.payment.repository.PaymentRepository;
import com.shop.domain.payment.service.PaymentLogService;
import com.shop.domain.payment.service.PaymentService;
import com.shop.domain.payment.service.TransactionRunner;
import com.shop.global.customs.CustomsCodeCipher;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import com.shop.global.response.PageResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 주문·공동구매 참여·참여 취소·구매 확정 (백엔드C) */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {

    /** 배송 완료 후 자동 구매 확정까지 기다리는 날 수 (12장 C5) */
    public static final int AUTO_CONFIRM_DAYS = 7;
    /** 내 주문 목록 한 페이지 최대 개수 (더 크게 요청하면 100으로 맞춤, 이 API에서만) */
    public static final int MY_ORDER_MAX_SIZE = 100;

    private static final DateTimeFormatter ORDER_NUMBER_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    /** 주문 번호 끝에 붙는 랜덤 문자 (헷갈리는 0·O·1·I는 뺐다) */
    private static final String ORDER_NUMBER_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int ORDER_NUMBER_RANDOM_LENGTH = 8;
    private static final String DEFAULT_CANCEL_REASON = "구매자 참여 취소";

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final PaymentRepository paymentRepository;
    private final MemberService memberService;
    private final GroupBuyService groupBuyService;
    private final GroupBuyParticipationService participationService;
    private final PurchaseLimitService purchaseLimitService;
    private final PaymentService paymentService;
    private final PaymentLogService paymentLogService;
    private final TransactionRunner transactionRunner;
    private final CustomsCodePolicy customsCodePolicy;
    private final CustomsCodeCipher customsCodeCipher;
    private final Clock clock;

    /**
     * 주문 생성 (설계서 9-3 흐름 ①~②). 결제 대기(PENDING) 주문을 만든다.
     * 공동구매마다 모집 중·기간 안·남은 수량·1인당 최대 구매 수량(이미 결제한 수량 포함, GROUP_BUY_007)을 확인하고,
     * 금액은 서버가 계산한다. 결제 대기 주문의 수량은 세지 않는다. (최종 판단은 결제 승인 때)
     * 1인 배송비는 지금 인원 구간의 배송비다. 아직 참여하지 않은 회원이면 본인을 포함한 인원(+1명)으로 구간을 고른다.
     * 수량은 여기서 차감하지 않고 결제 승인 때 조건부 UPDATE로 차감한다.
     */
    @Transactional
    public OrderCreateResponse createOrder(Long memberId, OrderCreateRequest request) {
        LocalDateTime now = LocalDateTime.now(clock);
        Member member = memberService.findMember(memberId);
        validateNoDuplicateGroupBuy(request.items());

        Order order = Order.create(member, generateOrderNumber(now), request.receiverName().strip(),
                request.receiverPhone(), request.address().strip());
        order.registerCustomsCode(customsCodeCipher.encrypt(customsCodePolicy.resolve(request.customsCode())));
        for (OrderItemRequest itemRequest : request.items()) {
            GroupBuy groupBuy = groupBuyService.findGroupBuy(itemRequest.groupBuyId());
            if (!groupBuy.isPurchasable(now)) {
                throw new CustomException(GroupBuyErrorCode.NOT_PURCHASABLE);
            }
            if (itemRequest.quantity() > groupBuy.getRemainingQuantity()) {
                throw new CustomException(OrderErrorCode.QUANTITY_EXCEEDED);
            }
            purchaseLimitService.validate(memberId, groupBuy, itemRequest.quantity(), null);
            boolean alreadyParticipating = purchaseLimitService.hasPaid(memberId, groupBuy.getId());
            order.addItem(groupBuy, itemRequest.quantity(), groupBuy.joinShippingFee(alreadyParticipating));
        }
        orderRepository.save(order);
        paymentLogService.record(order, PaymentEvent.REQUEST, order.getStatus().name(),
                "주문 생성 " + order.getTotalPrice() + "원");
        return OrderCreateResponse.from(order);
    }

    /** 내 주문 목록 (상태로 거르지 않음) */
    public PageResponse<OrderSummaryResponse> getMyOrders(Long memberId, Pageable pageable) {
        return getMyOrders(memberId, null, pageable);
    }

    /**
     * 내 주문 목록. statuses가 비어 있으면(null·빈 목록·null 값만) 거르지 않고 예전과 같은 쿼리를 쓴다.
     * 거르기는 DB 쿼리에서 하므로 페이지·개수(totalElements)가 거른 결과 기준이다.
     * 한 페이지 크기는 최대 100 (넘으면 100으로 맞춤).
     */
    public PageResponse<OrderSummaryResponse> getMyOrders(Long memberId, Collection<OrderStatus> statuses,
                                                          Pageable pageable) {
        Pageable limited = limitMyOrderPageSize(pageable);
        Set<OrderStatus> filter = statusFilter(statuses);
        Page<Order> orders = filter.isEmpty()
                ? orderRepository.findByMemberId(memberId, limited)
                : orderRepository.findByMemberIdAndStatusIn(memberId, filter, limited);
        if (orders.hasContent()) {
            // 주문 상품·공동구매·상품을 한 번에 채운다 (주문마다 따로 조회하지 않게). 결과는 위 orders의 엔티티에 채워진다
            orderRepository.findAllWithItemsByIdIn(orders.map(Order::getId).getContent());
        }
        return PageResponse.from(orders.map(OrderSummaryResponse::from));
    }

    /** 한 페이지 크기가 100을 넘으면 100으로 맞춘다 (페이지 번호·정렬은 그대로) */
    static Pageable limitMyOrderPageSize(Pageable pageable) {
        if (pageable.isUnpaged() || pageable.getPageSize() <= MY_ORDER_MAX_SIZE) {
            return pageable;
        }
        return PageRequest.of(pageable.getPageNumber(), MY_ORDER_MAX_SIZE, pageable.getSort());
    }

    /** 거를 주문 상태 (null 값은 빼고 중복 제거). 비어 있으면 거르지 않는다 */
    private static Set<OrderStatus> statusFilter(Collection<OrderStatus> statuses) {
        Set<OrderStatus> filter = EnumSet.noneOf(OrderStatus.class);
        if (statuses != null) {
            statuses.stream().filter(Objects::nonNull).forEach(filter::add);
        }
        return filter;
    }

    /** 주문 상세 (본인 주문만, 아니면 ORDER_004) */
    public OrderDetailResponse getOrder(Long memberId, Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new CustomException(OrderErrorCode.ORDER_NOT_FOUND));
        if (!order.isOwnedBy(memberId)) {
            throw new CustomException(OrderErrorCode.NOT_ORDER_OWNER);
        }
        return toDetail(order, LocalDateTime.now(clock));
    }

    /**
     * 참여 취소·환불 (12장 C32 제안).
     * - 결제 대기: 주문만 취소 (수량을 차감한 적이 없음)
     * - 결제 완료: 공동구매 마감 전에만. 판매 수량·참여 인원을 되돌리고 토스로 전액 환불
     * - 그 밖의 상태, 또는 마감이 지났으면 ORDER_005
     * 토스 환불이 실패하면 전체 롤백(PAYMENT_004)하고, 트랜잭션이 끝난 뒤 실패 기록을 남긴다. (TransactionRunner 주석 참고)
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderDetailResponse cancelOrder(Long memberId, Long orderId, String reason) {
        try {
            return transactionRunner.inTransaction(() -> cancelOrderInTransaction(memberId, orderId, reason));
        } catch (RefundFailedException e) {
            paymentService.recordRefundFailure(e);
            throw e;
        }
    }

    private OrderDetailResponse cancelOrderInTransaction(Long memberId, Long orderId, String reason) {
        LocalDateTime now = LocalDateTime.now(clock);
        Order order = findOwnedOrderForUpdate(memberId, orderId);
        if (!order.isCancelable(now)) {
            throw new CustomException(OrderErrorCode.NOT_CANCELABLE);
        }
        String cancelReason = reason == null || reason.isBlank() ? DEFAULT_CANCEL_REASON : reason.strip();

        if (order.getStatus() == OrderStatus.PENDING) {
            order.cancel();
            paymentLogService.record(order, PaymentEvent.CANCEL, order.getStatus().name(), "결제 전 주문 취소: " + cancelReason);
            return toDetail(order, now);
        }

        // 결제 완료(마감 전): 판매 수량·참여 인원 되돌리기 → 주문 취소 → 토스 환불(맨 마지막, 실패하면 전체 롤백)
        int refundAmount = order.getActiveAmount();
        participationService.leave(order, order.getActiveItems(), now);
        order.cancel();
        paymentService.refund(order, refundAmount, cancelReason, "cancel-order-" + order.getId(), now);
        log.info("참여 취소·환불 완료: orderNumber={}, amount={}", order.getOrderNumber(), refundAmount);
        return toDetail(order, now);
    }

    /** 구매 확정 버튼 (12장 C5). 결제 완료이고 모든 상품이 배송 완료일 때만, 아니면 ORDER_006 */
    @Transactional
    public OrderDetailResponse confirmPurchase(Long memberId, Long orderId) {
        LocalDateTime now = LocalDateTime.now(clock);
        Order order = findOwnedOrderForUpdate(memberId, orderId);
        if (!order.isConfirmable()) {
            throw new CustomException(OrderErrorCode.NOT_CONFIRMABLE);
        }
        order.confirmPurchase(now);
        return toDetail(order, now);
    }

    /** 자동 구매 확정 후보 주문 ID (배송 완료 후 7일이 지난 결제 완료 주문) */
    public List<Long> findAutoConfirmTargetIds(LocalDateTime now) {
        return orderRepository.findAutoConfirmTargetIds(now.minusDays(AUTO_CONFIRM_DAYS));
    }

    /** 자동 구매 확정 (스케줄러가 주문마다 따로 트랜잭션으로 부른다). 확정했으면 true */
    @Transactional
    public boolean autoConfirm(Long orderId, LocalDateTime now) {
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || !order.isAutoConfirmable(now.minusDays(AUTO_CONFIRM_DAYS))) {
            return false;
        }
        order.confirmPurchase(now);
        log.info("자동 구매 확정: orderNumber={}", order.getOrderNumber());
        return true;
    }

    /**
     * 리뷰 작성 자격 확인 (백엔드B ReviewService.validatePurchaseConfirmed에서 호출하는 용도).
     * 주문 상품이 memberId 본인 주문에 속하고, 그 상품이 productId와 같고,
     * 구매 확정(CONFIRMED)된 주문의 취소되지 않은 상품이면 true.
     * 중복 리뷰 확인은 review.order_item_id UNIQUE(12장 C24) 기준이라 ReviewRepository.existsByOrderItemId에서 한다.
     */
    public boolean isPurchaseConfirmed(Long memberId, Long productId, Long orderItemId) {
        if (memberId == null || productId == null || orderItemId == null) {
            return false;
        }
        return orderItemRepository.findWithOrderAndGroupBuyById(orderItemId)
                .filter(item -> item.getOrder().isOwnedBy(memberId))
                .filter(item -> productId.equals(item.getGroupBuy().getProduct().getId()))
                .filter(item -> item.isActive() && item.getOrder().getStatus() == OrderStatus.CONFIRMED)
                .isPresent();
    }

    /**
     * 주문 상품별 배송비 절감액 (리뷰 응답의 savingAmount, 백엔드B ReviewService에서 호출). OrderItem.getSavingAmount() 규칙 그대로.
     * 주문 상품 ID 목록을 한 번에 조회한다 (리뷰마다 따로 조회하지 않게).
     * 없는 주문 상품 ID는 결과에 넣지 않는다 (get하면 null). 값이 null인 항목(취소·실패)도 있다.
     */
    public Map<Long, Integer> getSavingAmounts(Collection<Long> orderItemIds) {
        Map<Long, Integer> savings = new HashMap<>();
        if (orderItemIds == null || orderItemIds.isEmpty()) {
            return savings;
        }
        for (OrderItem item : orderItemRepository.findAllWithOrderAndGroupBuyByIdIn(orderItemIds)) {
            savings.put(item.getId(), item.getSavingAmount());
        }
        return savings;
    }

    private Order findOwnedOrderForUpdate(Long memberId, Long orderId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new CustomException(OrderErrorCode.ORDER_NOT_FOUND));
        if (!order.isOwnedBy(memberId)) {
            throw new CustomException(OrderErrorCode.NOT_ORDER_OWNER);
        }
        return order;
    }

    private OrderDetailResponse toDetail(Order order, LocalDateTime now) {
        Payment payment = paymentRepository.findByOrderId(order.getId()).orElse(null);
        return OrderDetailResponse.of(order, payment, now);
    }

    /** 한 주문에 같은 공동구매가 두 번 들어오면 COMMON_001 (수량을 합쳐서 보내야 함) */
    private void validateNoDuplicateGroupBuy(List<OrderItemRequest> items) {
        Set<Long> groupBuyIds = new HashSet<>();
        for (OrderItemRequest item : items) {
            if (!groupBuyIds.add(item.groupBuyId())) {
                throw new CustomException(CommonErrorCode.INVALID_INPUT,
                        "items: 같은 공동구매가 두 번 들어 있습니다. 수량을 합쳐서 보내 주세요. (groupBuyId=" + item.groupBuyId() + ")");
            }
        }
    }

    /** 주문 번호: ORD + 주문 시각(yyyyMMddHHmmss) + '-' + 랜덤 8자. 예) ORD20261207153000-K7QX2M9A */
    private String generateOrderNumber(LocalDateTime now) {
        StringBuilder orderNumber = new StringBuilder("ORD").append(now.format(ORDER_NUMBER_TIME)).append('-');
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < ORDER_NUMBER_RANDOM_LENGTH; i++) {
            orderNumber.append(ORDER_NUMBER_CHARS.charAt(random.nextInt(ORDER_NUMBER_CHARS.length())));
        }
        return orderNumber.toString();
    }
}
