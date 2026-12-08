package com.shop.domain.order.validator;

import com.shop.domain.member.validator.MemberWithdrawalValidator;
import com.shop.domain.order.exception.OrderErrorCode;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 회원 탈퇴 전 검사: 진행 중인 주문(결제 완료 후 구매 확정·환불 전)이 있으면 탈퇴할 수 없다. (ORDER_008)
 * 결제 대기(PENDING) 주문은 돈이 오가지 않았으므로 막지 않는다. (탈퇴하면 토큰이 막혀 결제할 수도 없음)
 */
@Component
@RequiredArgsConstructor
public class OrderWithdrawalValidator implements MemberWithdrawalValidator {

    private final OrderRepository orderRepository;

    @Override
    public void validate(Long memberId) {
        if (orderRepository.existsInProgress(memberId)) {
            throw new CustomException(OrderErrorCode.ORDER_IN_PROGRESS);
        }
    }
}
