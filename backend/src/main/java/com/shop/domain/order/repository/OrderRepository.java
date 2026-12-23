package com.shop.domain.order.repository;

import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long> {

    /** 주문 행을 잠그고 조회 (SELECT ... FOR UPDATE). 결제 승인·취소·구매 확정이 한 주문을 동시에 바꾸지 못하게 한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :orderId")
    Optional<Order> findByIdForUpdate(@Param("orderId") Long orderId);

    /** 주문 번호(= 토스 orderId)로 잠그고 조회 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.orderNumber = :orderNumber")
    Optional<Order> findByOrderNumberForUpdate(@Param("orderNumber") String orderNumber);

    /** 기준 시각 이전에 만들어져 아직 결제 대기(PENDING)인 주문 ID (정리 스케줄러) */
    @Query("select o.id from Order o where o.status = com.shop.domain.order.entity.OrderStatus.PENDING"
            + " and o.createdAt <= :createdBefore order by o.id")
    List<Long> findPendingIdsCreatedBefore(@Param("createdBefore") LocalDateTime createdBefore);

    /** 내 주문 목록 (정렬은 Pageable로) */
    Page<Order> findByMemberId(Long memberId, Pageable pageable);

    /**
     * 내 주문 목록 중 주문 상태가 statuses에 든 것만 (정렬은 Pageable로).
     * 개수(count) 쿼리에도 같은 조건이 들어가 totalElements·hasNext가 거른 결과 기준이 된다.
     */
    Page<Order> findByMemberIdAndStatusIn(Long memberId, Collection<OrderStatus> statuses, Pageable pageable);

    /**
     * 주문들의 주문 상품·공동구매·상품을 한 번에 불러온다 (내 주문 목록의 N+1 방지).
     * 페이지 조회와 컬렉션 fetch join을 한 쿼리로 하면 메모리에서 페이지를 나누게 되므로, 페이지로 받은 주문 ID로 따로 부른다.
     * 같은 트랜잭션에서 이미 불러온 Order의 orderItems가 이 결과로 채워진다.
     */
    @Query("select o from Order o left join fetch o.orderItems i left join fetch i.groupBuy g left join fetch g.product"
            + " where o.id in :orderIds order by o.id, i.id")
    List<Order> findAllWithItemsByIdIn(@Param("orderIds") Collection<Long> orderIds);

    /** 진행 중인 주문(결제 완료 후 구매 확정·환불 전)이 있는지 (회원 탈퇴 전 검사) */
    @Query("select case when count(o) > 0 then true else false end from Order o"
            + " where o.member.id = :memberId and o.status = com.shop.domain.order.entity.OrderStatus.PAID")
    boolean existsInProgress(@Param("memberId") Long memberId);

    /**
     * 자동 구매 확정 후보: 결제 완료 주문 중, 남은(취소되지 않은) 상품이 있고
     * 남은 상품의 공동구매가 모두 기준 시각(deliveredBefore) 이전에 배송 완료된 주문.
     */
    @Query("select o.id from Order o"
            + " where o.status = com.shop.domain.order.entity.OrderStatus.PAID"
            + " and exists (select i.id from OrderItem i where i.order = o"
            + "   and i.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED)"
            + " and not exists (select i2.id from OrderItem i2 join i2.groupBuy g where i2.order = o"
            + "   and i2.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED"
            + "   and (g.deliveredAt is null or g.deliveredAt > :deliveredBefore))"
            + " order by o.id")
    List<Long> findAutoConfirmTargetIds(@Param("deliveredBefore") LocalDateTime deliveredBefore);
    /**
     * 개인통관고유부호 삭제 대상 (CustomsCodeRetentionService). 통관부호가 남아 있는 주문 중
     * 취소·승인 실패 주문 전부, 또는 결제 완료·구매 확정 주문 중 남은 상품이 있고 남은 상품의 공동구매가
     * 모두 기준 시각(deliveredBefore) 이전에 배송 완료된 주문.
     */
    @Query("select o.id from Order o where (o.customsCode is not null or o.maskedCustomsCode is not null) and ("
            + " o.status in (com.shop.domain.order.entity.OrderStatus.CANCELED, com.shop.domain.order.entity.OrderStatus.FAILED)"
            + " or (o.status in (com.shop.domain.order.entity.OrderStatus.PAID, com.shop.domain.order.entity.OrderStatus.CONFIRMED)"
            + "   and exists (select i.id from OrderItem i where i.order = o"
            + "     and i.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED)"
            + "   and not exists (select i2.id from OrderItem i2 join i2.groupBuy g where i2.order = o"
            + "     and i2.status = com.shop.domain.order.entity.OrderItemStatus.ORDERED"
            + "     and (g.deliveredAt is null or g.deliveredAt > :deliveredBefore))))"
            + " order by o.id")
    List<Long> findCustomsCodePurgeTargetIds(@Param("deliveredBefore") LocalDateTime deliveredBefore);

    /** 읽을 수 없는 형식("v2:"가 아닌 값)의 개인통관고유부호가 저장된 주문 (CustomsCodeFormatChecker) */
    @Query("select o.id from Order o where o.customsCode is not null and o.customsCode not like 'v2:%' order by o.id")
    List<Long> findUnsupportedCustomsCodeOrderIds();

    /** 개인통관고유부호(암호문·마스킹 값)를 null로 지운다 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Order o set o.customsCode = null, o.maskedCustomsCode = null where o.id in :orderIds")
    int clearCustomsCode(@Param("orderIds") List<Long> orderIds);
}
