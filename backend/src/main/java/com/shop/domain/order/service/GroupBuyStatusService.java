package com.shop.domain.order.service;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.order.dto.ShippingStatusResponse;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderItem;
import com.shop.domain.order.exception.OrderErrorCode;
import com.shop.domain.order.repository.GroupBuyStockRepository;
import com.shop.global.exception.CustomException;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 공동구매 마감(SUCCESS/FAILED: 마감 시각·매진)·배송 단계 변경 (백엔드C) */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupBuyStatusService {

    private final GroupBuyStockRepository groupBuyStockRepository;
    private final EntityManager entityManager;
    private final Clock clock;

    /** 마감할 공동구매 ID: 모집 중인데 마감 시각이 지났거나 한정 수량이 다 팔린 것 */
    public List<Long> findClosableOpenIds(LocalDateTime now) {
        return groupBuyStockRepository.findClosableOpenIds(now);
    }

    /**
     * 마감 처리 (스케줄러가 공동구매마다 따로 트랜잭션으로 부른다).
     * 행을 잠근 뒤 마감 시각이 지났거나 다 팔렸으면 마감한다. 결과(SUCCESS/FAILED)는 GroupBuy.close()가 정한다.
     * (실패한 공동구매의 환불은 스케줄러가 이어서 한다)
     *
     * @return 바뀐 상태. 이미 마감됐거나 아직 마감 시각 전이고 수량이 남아 있으면 empty
     */
    @Transactional
    public Optional<GroupBuyStatus> close(Long groupBuyId, LocalDateTime now) {
        GroupBuy groupBuy = groupBuyStockRepository.findByIdForUpdate(groupBuyId).orElse(null);
        if (groupBuy == null || !groupBuy.isClosable(now)) {
            return Optional.empty();
        }
        String reason = now.isBefore(groupBuy.getEndAt()) ? "매진" : "마감 시각";
        groupBuy.close();
        logClosed(groupBuy, reason);
        return Optional.of(groupBuy.getStatus());
    }

    /**
     * 결제 승인 트랜잭션 안에서: 이 주문으로 한정 수량이 다 팔린 공동구매를 바로 마감한다. (C29)
     * 공동구매 행은 승인 트랜잭션이 판매 수량 조건부 UPDATE로 이미 잠그고 있어 새 잠금이 생기지 않고,
     * 승인이 롤백되면 마감도 함께 롤백된다. 결과(SUCCESS/FAILED)는 GroupBuy.close()가 정한다.
     * 판매 수량은 조건부 UPDATE로 바꿨으므로 엔티티를 다시 읽어 최신 값으로 판단한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void closeSoldOut(Order order) {
        for (OrderItem item : order.getActiveItems()) { // 공동구매 ID 순 (잠금 순서와 같음)
            GroupBuy groupBuy = item.getGroupBuy();
            entityManager.refresh(groupBuy);
            if (groupBuy.getStatus() == GroupBuyStatus.OPEN && groupBuy.isSoldOut()) {
                groupBuy.close();
                // 승인이 커밋된 뒤에만 남긴다 (토스 승인 뒤 DB 오류로 롤백되면 마감도 없던 일이 된다)
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        logClosed(groupBuy, "매진");
                    }
                });
            }
        }
    }

    private static void logClosed(GroupBuy groupBuy, String reason) {
        log.info("공동구매 마감({}): groupBuyId={}, status={}, participantCount={}/{}, currentCount={}/{}, "
                        + "finalShippingFee={}", reason, groupBuy.getId(), groupBuy.getStatus(),
                groupBuy.getParticipantCount(), groupBuy.getTargetCount(), groupBuy.getCurrentCount(),
                groupBuy.getMaxCount(), groupBuy.getFinalShippingFee());
    }

    /**
     * 배송 단계 변경 (관리자, 12장 C31 제안). 목표 달성(SUCCESS)한 공동구매만
     * NONE → READY → SHIPPING → DELIVERED 순서로 한 단계씩 바꾼다. DELIVERED가 되면 배송 완료 시각을 남긴다.
     */
    @Transactional
    public ShippingStatusResponse changeShippingStatus(Long groupBuyId, ShippingStatus next) {
        GroupBuy groupBuy = groupBuyStockRepository.findByIdForUpdate(groupBuyId)
                .orElseThrow(() -> new CustomException(GroupBuyErrorCode.GROUP_BUY_NOT_FOUND));
        if (!groupBuy.canChangeShippingStatusTo(next)) {
            throw new CustomException(OrderErrorCode.SHIPPING_STATUS_NOT_CHANGEABLE,
                    OrderErrorCode.SHIPPING_STATUS_NOT_CHANGEABLE.getMessage()
                            + " (현재 " + groupBuy.getStatus() + " / " + groupBuy.getShippingStatus() + ")");
        }
        groupBuy.changeShippingStatus(next, LocalDateTime.now(clock));
        log.info("배송 단계 변경: groupBuyId={}, shippingStatus={}", groupBuyId, next);
        return ShippingStatusResponse.from(groupBuy);
    }
}
