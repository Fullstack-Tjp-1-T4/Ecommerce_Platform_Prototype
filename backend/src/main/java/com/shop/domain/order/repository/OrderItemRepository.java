package com.shop.domain.order.repository;

import com.shop.domain.order.entity.OrderItem;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    /**
     * 공동구매의 배송 대상 (관리자 운송장 입력 화면): 결제 완료·구매 확정 주문의 취소되지 않은 상품, 주문 상품 id 순.
     * 수령인 정보가 있는 주문을 함께 불러온다 (N+1 방지). 정렬은 쿼리에 고정한다
     */
    @Query(value = "select i from OrderItem i join fetch i.order o where i.groupBuy.id = :groupBuyId"
            + " and i.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED"
            + " and o.status in (com.shop.domain.order.entity.OrderStatus.PAID,"
            + " com.shop.domain.order.entity.OrderStatus.CONFIRMED)"
            + " order by i.id",
            countQuery = "select count(i) from OrderItem i join i.order o where i.groupBuy.id = :groupBuyId"
                    + " and i.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED"
                    + " and o.status in (com.shop.domain.order.entity.OrderStatus.PAID,"
                    + " com.shop.domain.order.entity.OrderStatus.CONFIRMED)")
    Page<OrderItem> findShipmentTargets(@Param("groupBuyId") Long groupBuyId, Pageable pageable);

    /** 배송 대상 중 운송장을 아직 넣지 않은 수 */
    @Query("select count(i) from OrderItem i join i.order o where i.groupBuy.id = :groupBuyId"
            + " and i.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED"
            + " and o.status in (com.shop.domain.order.entity.OrderStatus.PAID,"
            + " com.shop.domain.order.entity.OrderStatus.CONFIRMED)"
            + " and i.trackingNumber is null")
    long countMissingTracking(@Param("groupBuyId") Long groupBuyId);

    /** 여러 주문 상품을 주문·공동구매와 함께 한 번에 (리뷰 목록의 배송비 절감액 계산, N+1 방지) */
    @Query("select i from OrderItem i join fetch i.order join fetch i.groupBuy where i.id in :orderItemIds")
    List<OrderItem> findAllWithOrderAndGroupBuyByIdIn(@Param("orderItemIds") Collection<Long> orderItemIds);

    /**
     * 같은 회원이 이 공동구매에 다른 주문으로 이미 참여 중인지 (결제 완료·구매 확정 주문의 취소되지 않은 상품 기준).
     * 참여 인원은 회원 1명당 1번만 센다. (12장 C12 제안: 추가 참여는 수량만 늘어남)
     */
    @Query("select case when count(i) > 0 then true else false end from OrderItem i"
            + " where i.groupBuy.id = :groupBuyId and i.order.member.id = :memberId and i.order.id <> :excludeOrderId"
            + " and i.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED"
            + " and i.order.status in (com.shop.domain.order.entity.OrderStatus.PAID,"
            + " com.shop.domain.order.entity.OrderStatus.CONFIRMED)")
    boolean existsOtherParticipation(@Param("memberId") Long memberId, @Param("groupBuyId") Long groupBuyId,
                                     @Param("excludeOrderId") Long excludeOrderId);

    /**
     * 회원이 이 공동구매에서 이미 결제한 수량 (1인당 구매 수량 제한용, PurchaseLimitService).
     * 결제 완료·구매 확정 주문의 취소·환불되지 않은 상품만 센다. 결제 대기(PENDING) 주문은 세지 않는다.
     * excludeOrderId가 null이 아니면 그 주문은 뺀다. (결제 승인 중인 주문 자신)
     */
    @Query("select coalesce(sum(i.quantity), 0) from OrderItem i"
            + " where i.groupBuy.id = :groupBuyId and i.order.member.id = :memberId"
            + " and (:excludeOrderId is null or i.order.id <> :excludeOrderId)"
            + " and i.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED"
            + " and i.order.status in (com.shop.domain.order.entity.OrderStatus.PAID,"
            + " com.shop.domain.order.entity.OrderStatus.CONFIRMED)")
    long sumPaidQuantity(@Param("memberId") Long memberId, @Param("groupBuyId") Long groupBuyId,
                         @Param("excludeOrderId") Long excludeOrderId);

    /** 자동 환불 대상: 실패(FAILED)한 공동구매에 들어 있는 결제 완료 주문의 취소되지 않은 상품 (스케줄러) */
    @Query("select i.id from OrderItem i"
            + " where i.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED"
            + " and i.order.status = com.shop.domain.order.entity.OrderStatus.PAID"
            + " and i.groupBuy.status = com.shop.domain.groupbuy.entity.GroupBuyStatus.FAILED"
            + " order by i.id")
    List<Long> findRefundTargetIds();

    /**
     * 배송비 차액 환불 대상: 목표 달성(SUCCESS)한 공동구매에 들어 있는 결제 완료·구매 확정 주문의 취소되지 않은 상품 중
     * 확정 배송비보다 1인 배송비를 더 냈고 아직 차액을 돌려받지 않은 것 (스케줄러)
     */
    @Query("select i.id from OrderItem i"
            + " where i.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED"
            + " and i.order.status in (com.shop.domain.order.entity.OrderStatus.PAID,"
            + " com.shop.domain.order.entity.OrderStatus.CONFIRMED)"
            + " and i.groupBuy.status = com.shop.domain.groupbuy.entity.GroupBuyStatus.SUCCESS"
            + " and i.groupBuy.finalShippingFee is not null and i.shippingFee > i.groupBuy.finalShippingFee"
            + " and i.shippingRefundAmount = 0"
            + " order by i.id")
    List<Long> findShippingRefundTargetIds();

    /** 주문 상품이 속한 주문 ID (주문 행을 먼저 잠근 뒤 상품을 다시 읽기 위해 ID만 가져온다) */
    @Query("select i.order.id from OrderItem i where i.id = :orderItemId")
    Optional<Long> findOrderIdById(@Param("orderItemId") Long orderItemId);

    /** 리뷰 작성 자격 확인용: 주문·공동구매를 함께 조회 */
    @Query("select i from OrderItem i join fetch i.order join fetch i.groupBuy where i.id = :orderItemId")
    Optional<OrderItem> findWithOrderAndGroupBuyById(@Param("orderItemId") Long orderItemId);
}
