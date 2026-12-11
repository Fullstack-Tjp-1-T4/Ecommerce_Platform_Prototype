package com.shop.domain.order.service;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 1인당 구매 수량 제한 (group_buy.max_per_member). 장바구니 담기·수량 변경, 주문 생성, 결제 승인이 모두 여기서 확인한다.
 * <p>
 * 회원이 이미 산 수량 = 결제 완료(PAID)·구매 확정(CONFIRMED) 주문에서 취소·환불되지 않은 수량.
 * 결제 대기(PENDING) 주문은 세지 않는다. 결제창을 닫아 버려진 대기 주문 때문에 다시 주문하지 못하는 일을 막기 위해서다.
 * 대기 주문을 여러 개 만들어도 최종 판단은 결제 승인 때 하므로, 제한을 넘는 주문은 토스를 부르기 전에 막힌다.
 * <p>
 * 결제 승인에서는 판매 수량 조건부 UPDATE로 공동구매 행을 잠근 뒤에 부른다(GroupBuyParticipationService.join).
 * 같은 회원이 같은 공동구매에 동시에 승인을 보내도 하나씩 처리되고, 뒤 요청은 앞 요청이 커밋한 수량을 보고 센다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PurchaseLimitService {

    private final OrderItemRepository orderItemRepository;

    /** 이 회원이 이 공동구매에 결제한(취소·환불되지 않은) 수량이 있는지 = 이미 참여 중인지 (인원 구간 배송비 계산용) */
    public boolean hasPaid(Long memberId, Long groupBuyId) {
        return orderItemRepository.sumPaidQuantity(memberId, groupBuyId, null) > 0;
    }

    /**
     * 이미 결제한 수량 + quantity가 1인당 최대 구매 수량을 넘으면 GROUP_BUY_007.
     *
     * @param quantity       이번에 더할 수량 (장바구니는 담긴 수량 포함, 주문·승인은 그 주문의 수량)
     * @param excludeOrderId 이미 결제한 수량에서 뺄 주문 (결제 승인 중인 주문 자신). 없으면 null
     */
    public void validate(Long memberId, GroupBuy groupBuy, int quantity, Long excludeOrderId) {
        long paid = orderItemRepository.sumPaidQuantity(memberId, groupBuy.getId(), excludeOrderId);
        if (paid + quantity > groupBuy.getMaxPerMember()) {
            throw new CustomException(GroupBuyErrorCode.PER_MEMBER_LIMIT_EXCEEDED,
                    GroupBuyErrorCode.PER_MEMBER_LIMIT_EXCEEDED.getMessage()
                            + " (1인 최대 " + groupBuy.getMaxPerMember() + "개, 이미 결제한 수량 " + paid + "개)");
        }
    }
}
