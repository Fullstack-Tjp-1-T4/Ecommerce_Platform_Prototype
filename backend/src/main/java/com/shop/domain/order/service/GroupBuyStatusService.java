package com.shop.domain.order.service;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.order.dto.ShippingStatusResponse;
import com.shop.domain.order.exception.OrderErrorCode;
import com.shop.domain.order.repository.GroupBuyStockRepository;
import com.shop.global.exception.CustomException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 공동구매 마감(SUCCESS/FAILED)·배송 단계 변경 (백엔드C) */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupBuyStatusService {

    private final GroupBuyStockRepository groupBuyStockRepository;
    private final Clock clock;

    /** 마감 시각이 지났는데 아직 모집 중인 공동구매 ID */
    public List<Long> findExpiredOpenIds(LocalDateTime now) {
        return groupBuyStockRepository.findExpiredOpenIds(now);
    }

    /**
     * 마감 처리 (스케줄러가 공동구매마다 따로 트랜잭션으로 부른다).
     * 행을 잠근 뒤 참여 인원이 목표 인원 이상이면 SUCCESS, 아니면 FAILED. (실패한 공동구매의 환불은 스케줄러가 이어서 한다)
     *
     * @return 바뀐 상태. 이미 마감됐거나 아직 마감 시각 전이면 empty
     */
    @Transactional
    public Optional<GroupBuyStatus> close(Long groupBuyId, LocalDateTime now) {
        GroupBuy groupBuy = groupBuyStockRepository.findByIdForUpdate(groupBuyId).orElse(null);
        if (groupBuy == null || groupBuy.getStatus() != GroupBuyStatus.OPEN || groupBuy.getEndAt().isAfter(now)) {
            return Optional.empty();
        }
        groupBuy.close();
        log.info("공동구매 마감: groupBuyId={}, status={}, participantCount={}/{}", groupBuyId, groupBuy.getStatus(),
                groupBuy.getParticipantCount(), groupBuy.getTargetCount());
        return Optional.of(groupBuy.getStatus());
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
