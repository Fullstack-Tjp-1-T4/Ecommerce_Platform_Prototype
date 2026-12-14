package com.shop.domain.order.service;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderItem;
import com.shop.domain.order.exception.OrderErrorCode;
import com.shop.domain.order.repository.GroupBuyStockRepository;
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.global.exception.CustomException;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공동구매 참여 수량·인원 변경 (백엔드C). group_buy의 current_count·participant_count는 여기서만 바꾼다.
 * - 판매 수량(current_count): 결제 승인 시 +수량, 마감 전 참여 취소 시 -수량
 * - 참여 인원(participant_count): 회원 1명당 1번만 센다. (12장 C12 제안: 같은 회원의 추가 참여는 수량만 늘어남)
 * 여러 공동구매를 바꿀 때는 Order.getActiveItems()가 공동구매 ID 순으로 정렬해 주므로 잠금 순서가 항상 같다. (교착 방지)
 */
@Service
@RequiredArgsConstructor
public class GroupBuyParticipationService {

    private final GroupBuyStockRepository groupBuyStockRepository;
    private final OrderItemRepository orderItemRepository;
    private final PurchaseLimitService purchaseLimitService;
    private final EntityManager entityManager;

    /**
     * 결제 승인 시 참여 처리. 조건부 UPDATE가 0건이면 ORDER_002(남은 수량 부족) 또는
     * GROUP_BUY_004(마감·모집 중 아님)을 던져 전체를 롤백한다.
     * 조건부 UPDATE로 공동구매 행을 잠근 뒤 1인당 최대 구매 수량을 확인한다(넘으면 GROUP_BUY_007).
     * 잠근 뒤에 세므로 같은 회원의 동시 승인도 하나씩 처리되고, 뒤 요청은 앞 요청이 결제한 수량을 센다.
     * 참여 인원을 반영한 뒤 그 인원 구간의 1인 배송비가 주문 때 정한 배송비보다 높으면 ORDER_009
     * (취소로 인원이 구간 경계 아래로 줄어든 경우. 결제창 금액은 바꿀 수 없으므로 다시 주문해야 한다).
     * 낮아졌으면 그대로 승인하고, 더 낸 만큼은 목표 달성 마감 때 차액 환불한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void join(Order order, LocalDateTime now) {
        Long memberId = order.getMember().getId();
        for (OrderItem item : order.getActiveItems()) {
            GroupBuy groupBuy = item.getGroupBuy();
            Long groupBuyId = groupBuy.getId();
            if (groupBuyStockRepository.increaseCurrentCount(groupBuyId, item.getQuantity(), now) == 0) {
                // 이유를 가리려면 최신 상태가 필요하다 (그사이 스케줄러가 마감했을 수 있음). 검사는 장바구니와 같은 isPurchasable
                entityManager.refresh(groupBuy);
                if (groupBuy.isPurchasable(now)) {
                    throw new CustomException(OrderErrorCode.QUANTITY_EXCEEDED);
                }
                throw new CustomException(GroupBuyErrorCode.NOT_PURCHASABLE);
            }
            purchaseLimitService.validate(memberId, groupBuy, item.getQuantity(), order.getId());
            if (!orderItemRepository.existsOtherParticipation(memberId, groupBuyId, order.getId())) {
                groupBuyStockRepository.increaseParticipantCount(groupBuyId);
            }
            entityManager.refresh(groupBuy); // 조건부 UPDATE로 바뀐 참여 인원 (행은 이미 잠겨 있음)
            if (groupBuy.shippingFeeFor(groupBuy.getParticipantCount()) > item.getShippingFee()) {
                throw new CustomException(OrderErrorCode.SHIPPING_FEE_CHANGED);
            }
        }
    }

    /**
     * 마감 전 참여 취소 시 되돌리기. 처리하는 사이에 마감됐으면(조건부 UPDATE 0건) ORDER_005를 던져 전체를 롤백한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void leave(Order order, List<OrderItem> items, LocalDateTime now) {
        Long memberId = order.getMember().getId();
        for (OrderItem item : items) {
            Long groupBuyId = item.getGroupBuy().getId();
            if (groupBuyStockRepository.decreaseCurrentCount(groupBuyId, item.getQuantity(), now) == 0) {
                throw new CustomException(OrderErrorCode.NOT_CANCELABLE);
            }
            if (!orderItemRepository.existsOtherParticipation(memberId, groupBuyId, order.getId())) {
                groupBuyStockRepository.decreaseParticipantCount(groupBuyId);
            }
        }
    }
}
