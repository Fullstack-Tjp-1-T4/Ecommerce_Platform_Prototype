package com.shop.domain.order.service;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.order.dto.ShipmentListResponse;
import com.shop.domain.order.dto.ShipmentResponse;
import com.shop.domain.order.dto.TrackingRegisterRequest;
import com.shop.domain.order.dto.TrackingRegisterResponse;
import com.shop.domain.order.entity.Carrier;
import com.shop.domain.order.entity.OrderItem;
import com.shop.domain.order.exception.OrderErrorCode;
import com.shop.domain.order.repository.GroupBuyStockRepository;
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import com.shop.global.response.PageResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 국내 배송 운송장 등록 (관리자). 운송장 번호·택배사만 저장하고, 사용자는 택배사 조회 페이지 링크로 확인한다.
 * - 저장 단위는 주문 상품: 국내 배송은 참여자(주문)마다 따로이고, 장바구니 주문은 공동구매마다 발송 시점이 다르다.
 * - 등록해도 배송 단계(공동구매 단위)는 바꾸지 않는다. 모두 넣으면(missingTrackingCount 0) 관리자가 기존 API로 SHIPPING으로 바꾼다.
 * - 같은 공동구매의 운송장 작업과 배송 단계 변경은 공동구매 행 잠금으로 차례대로 처리한다.
 * - 변경 로그에는 orderItemId·택배사·운송장 번호만 남긴다. 수령인 이름·연락처·주소는 절대 남기지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TrackingService {

    /** 배송 대상 목록 한 페이지 최대 크기 (일괄 등록 한도와 같게) */
    public static final int MAX_PAGE_SIZE = TrackingRegisterRequest.MAX_ITEMS;

    private final GroupBuyRepository groupBuyRepository;
    private final GroupBuyStockRepository groupBuyStockRepository;
    private final OrderItemRepository orderItemRepository;
    private final Clock clock;

    /** 공동구매의 배송 대상(결제 완료·구매 확정 주문의 취소되지 않은 상품) 목록, 주문 상품 id 순. 없는 공동구매 GROUP_BUY_001 */
    public ShipmentListResponse getShipments(Long groupBuyId, int page, int size) {
        if (!groupBuyRepository.existsById(groupBuyId)) {
            throw new CustomException(GroupBuyErrorCode.GROUP_BUY_NOT_FOUND);
        }
        PageResponse<ShipmentResponse> shipments = PageResponse.from(orderItemRepository
                .findShipmentTargets(groupBuyId, PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE)))
                .map(ShipmentResponse::from));
        return new ShipmentListResponse(orderItemRepository.countMissingTracking(groupBuyId), shipments);
    }

    /**
     * 운송장 일괄 등록·수정 (보낸 줄만 덮어씀). 한 줄이라도 틀리면 아무것도 저장하지 않는다.
     * 검사 순서: 없는 공동구매 GROUP_BUY_001 → 공동구매가 목표 달성·배송 준비 이후가 아님 ORDER_011
     *   → 같은 orderItemId 중복 COMMON_001 → 줄마다 [없는·다른 공동구매의 주문 상품 ORDER_012 → 등록할 수 없는 상태 ORDER_011].
     * 줄 오류 메시지에는 몇 번째 줄인지(items[i])와 orderItemId를 넣는다.
     */
    @Transactional
    public TrackingRegisterResponse registerTrackings(Long groupBuyId, List<TrackingRegisterRequest.Item> items) {
        GroupBuy groupBuy = lockShippableGroupBuy(groupBuyId);
        requireNoDuplicates(items);

        Map<Long, OrderItem> found = orderItemRepository.findAllWithOrderAndGroupBuyByIdIn(
                        items.stream().map(TrackingRegisterRequest.Item::orderItemId).toList()).stream()
                .collect(Collectors.toMap(OrderItem::getId, Function.identity()));
        List<OrderItem> targets = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            targets.add(requireRegistrable(found.get(items.get(i).orderItemId()), groupBuy, "items[" + i + "] (orderItemId="
                    + items.get(i).orderItemId() + ")"));
        }

        LocalDateTime now = LocalDateTime.now(clock);
        for (int i = 0; i < items.size(); i++) {
            OrderItem target = targets.get(i);
            Carrier before = target.getCarrier();
            String beforeNumber = target.getTrackingNumber();
            target.registerTracking(items.get(i).carrier(), items.get(i).trackingNumber(), now);
            log.info("운송장 등록: orderItemId={}, carrier={} -> {}, trackingNumber={} -> {}",
                    target.getId(), before, target.getCarrier(), beforeNumber, target.getTrackingNumber());
        }
        return new TrackingRegisterResponse(targets.stream().map(ShipmentResponse::from).toList(),
                orderItemRepository.countMissingTracking(groupBuyId));
    }

    /**
     * 운송장 삭제 (잘못 넣은 경우). 이미 없으면 그대로 200.
     * 없는 공동구매 GROUP_BUY_001, 공동구매·주문 상품 상태 ORDER_011, 없는·다른 공동구매의 주문 상품 ORDER_012
     */
    @Transactional
    public ShipmentResponse deleteTracking(Long groupBuyId, Long orderItemId) {
        GroupBuy groupBuy = lockShippableGroupBuy(groupBuyId);
        OrderItem target = requireRegistrable(
                orderItemRepository.findAllWithOrderAndGroupBuyByIdIn(List.of(orderItemId)).stream().findFirst()
                        .orElse(null),
                groupBuy, "orderItemId=" + orderItemId);

        Carrier before = target.getCarrier();
        String beforeNumber = target.getTrackingNumber();
        target.clearTracking(LocalDateTime.now(clock));
        log.info("운송장 삭제: orderItemId={}, carrier={}, trackingNumber={}", target.getId(), before, beforeNumber);
        return ShipmentResponse.from(target);
    }

    /** 공동구매 행을 잠그고, 목표 달성(SUCCESS)·배송 준비(READY) 이후인지 확인한다 */
    private GroupBuy lockShippableGroupBuy(Long groupBuyId) {
        GroupBuy groupBuy = groupBuyStockRepository.findByIdForUpdate(groupBuyId)
                .orElseThrow(() -> new CustomException(GroupBuyErrorCode.GROUP_BUY_NOT_FOUND));
        if (groupBuy.getStatus() != GroupBuyStatus.SUCCESS || groupBuy.getShippingStatus() == ShippingStatus.NONE) {
            throw new CustomException(OrderErrorCode.TRACKING_NOT_REGISTRABLE,
                    OrderErrorCode.TRACKING_NOT_REGISTRABLE.getMessage()
                            + " (현재 공동구매 " + groupBuy.getStatus() + " / 배송 " + groupBuy.getShippingStatus() + ")");
        }
        return groupBuy;
    }

    private static void requireNoDuplicates(List<TrackingRegisterRequest.Item> items) {
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            if (!seen.add(items.get(i).orderItemId())) {
                throw new CustomException(CommonErrorCode.INVALID_INPUT,
                        "items[" + i + "].orderItemId: 같은 주문 상품이 두 번 들어 있습니다.");
            }
        }
    }

    /** 이 공동구매의 주문 상품이고 운송장을 등록할 수 있는 상태인지 (where는 오류 메시지에 붙일 위치) */
    private static OrderItem requireRegistrable(OrderItem item, GroupBuy groupBuy, String where) {
        if (item == null || !item.getGroupBuy().getId().equals(groupBuy.getId())) {
            throw new CustomException(OrderErrorCode.ORDER_ITEM_NOT_FOUND,
                    where + ": " + OrderErrorCode.ORDER_ITEM_NOT_FOUND.getMessage());
        }
        if (!item.isTrackingRegistrable()) {
            throw new CustomException(OrderErrorCode.TRACKING_NOT_REGISTRABLE,
                    where + ": " + OrderErrorCode.TRACKING_NOT_REGISTRABLE.getMessage()
                            + " (현재 주문 " + item.getOrder().getStatus() + " / 주문 상품 " + item.getStatus() + ")");
        }
        return item;
    }
}
