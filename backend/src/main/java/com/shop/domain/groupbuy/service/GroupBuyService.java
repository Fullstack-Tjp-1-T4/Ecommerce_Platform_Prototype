package com.shop.domain.groupbuy.service;

import com.shop.domain.groupbuy.dto.GroupBuyCreateRequest;
import com.shop.domain.groupbuy.dto.GroupBuyDetailResponse;
import com.shop.domain.groupbuy.dto.GroupBuyListResponse;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.service.ProductService;
import com.shop.global.exception.CustomException;
import com.shop.global.response.PageResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupBuyService {

    private final GroupBuyRepository groupBuyRepository;
    private final ProductService productService;
    private final Clock clock;

    /**
     * 공동구매 엔티티 조회 (다른 도메인에서도 사용).
     * 예: {@code GroupBuy groupBuy = groupBuyService.findGroupBuy(groupBuyId);}
     * 없으면 GROUP_BUY_001
     */
    public GroupBuy findGroupBuy(Long groupBuyId) {
        return groupBuyRepository.findById(groupBuyId)
                .orElseThrow(() -> new CustomException(GroupBuyErrorCode.GROUP_BUY_NOT_FOUND));
    }

    /**
     * 공동구매 등록 (관리자).
     * 같은 상품에 status=OPEN인 공동구매가 있으면 GROUP_BUY_005 (마감 시각이 지났어도 스케줄러가 아직 닫지 않았으면 막는다).
     * SUCCESS·FAILED로 끝난 뒤에는 다시 열 수 있다. 동시 등록은 상품 행 잠금으로 한 번에 하나씩 확인한다.
     * 1인당 최대 구매 수량이 floor(한정 수량 / 목표 인원)을 넘으면 GROUP_BUY_006 (매진이면 항상 목표 달성이 되도록)
     * 인원 구간별 배송비가 10명 미만 ≥ 10~19명 ≥ 20명 이상이 아니면 GROUP_BUY_008
     */
    @Transactional
    public Long createGroupBuy(GroupBuyCreateRequest request) {
        Product product = productService.findProductForUpdate(request.productId());
        validatePeriod(request.startAt(), request.endAt());
        if (request.maxCount() < request.targetCount()) {
            throw new CustomException(GroupBuyErrorCode.INVALID_MAX_COUNT);
        }
        int maxAllowed = GroupBuy.maxAllowedPerMember(request.maxCount(), request.targetCount());
        if (request.maxPerMember() < 1 || request.maxPerMember() > maxAllowed) {
            throw new CustomException(GroupBuyErrorCode.INVALID_MAX_PER_MEMBER,
                    GroupBuyErrorCode.INVALID_MAX_PER_MEMBER.getMessage() + " (최대 " + maxAllowed + "개)");
        }
        ShippingFeeTiers tiers = new ShippingFeeTiers(request.shippingFeeTier1(), request.shippingFeeTier2(),
                request.shippingFeeTier3());
        if (!tiers.isValid()) {
            throw new CustomException(GroupBuyErrorCode.INVALID_SHIPPING_FEE_TIERS);
        }
        if (groupBuyRepository.existsByProductIdAndStatus(product.getId(), GroupBuyStatus.OPEN)) {
            throw new CustomException(GroupBuyErrorCode.ALREADY_OPEN);
        }

        GroupBuy groupBuy = GroupBuy.create(product, request.originCountry(), request.itemPrice(),
                request.totalShippingFee(), request.soloShippingFee(), tiers, request.targetCount(),
                request.maxCount(), request.maxPerMember(), request.startAt(), request.endAt());
        return groupBuyRepository.save(groupBuy).getId();
    }

    /** 공동구매 목록 (status, productId는 선택) */
    public PageResponse<GroupBuyListResponse> getGroupBuys(GroupBuyStatus status, Long productId,
                                                           Pageable pageable) {
        return PageResponse.from(
                groupBuyRepository.search(status, productId, pageable).map(GroupBuyListResponse::from));
    }

    /** 공동구매 상세 */
    public GroupBuyDetailResponse getGroupBuy(Long groupBuyId) {
        GroupBuy groupBuy = groupBuyRepository.findWithProductById(groupBuyId)
                .orElseThrow(() -> new CustomException(GroupBuyErrorCode.GROUP_BUY_NOT_FOUND));
        return GroupBuyDetailResponse.from(groupBuy);
    }

    /** 종료 일시는 시작 일시보다 뒤이고, 아직 지나지 않아야 한다. */
    private void validatePeriod(LocalDateTime startAt, LocalDateTime endAt) {
        if (!endAt.isAfter(startAt) || !endAt.isAfter(LocalDateTime.now(clock))) {
            throw new CustomException(GroupBuyErrorCode.INVALID_PERIOD);
        }
    }
}
