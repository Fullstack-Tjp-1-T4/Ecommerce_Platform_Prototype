package com.shop.domain.payment.repository;

import com.shop.domain.payment.entity.PaymentEvent;
import com.shop.domain.payment.entity.PaymentLog;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentLogRepository extends JpaRepository<PaymentLog, Long> {

    List<PaymentLog> findByOrderIdOrderByIdAsc(Long orderId);

    /** 이 주문 상품에 기준 시각 이후 남은 이벤트가 있는지 (자동 환불 재시도 간격 조절용) */
    boolean existsByOrderItemIdAndEventAndCreatedAtAfter(Long orderItemId, PaymentEvent event, LocalDateTime after);

    /** 이 주문 상품에 남은 이벤트 수 (자동 환불 실패 횟수) */
    long countByOrderItemIdAndEvent(Long orderItemId, PaymentEvent event);

    /**
     * 보상 취소를 끝내지 못한 승인 실패(FAILED) 주문 ID: 결과 코드가 resultCodes인 FAIL 기록이 있고, CANCEL 기록은 없는 주문.
     * (보상 취소 전 조회 실패·보상 취소 실패. 정리 스케줄러가 토스에 다시 확인한다)
     */
    @Query("select distinct l.order.id from PaymentLog l"
            + " where l.event = com.shop.domain.payment.entity.PaymentEvent.FAIL and l.resultCode in :resultCodes"
            + " and l.order.status = com.shop.domain.order.entity.OrderStatus.FAILED"
            + " and not exists (select c.id from PaymentLog c where c.order = l.order"
            + "   and c.event = com.shop.domain.payment.entity.PaymentEvent.CANCEL)"
            + " order by l.order.id")
    List<Long> findFailedOrderIdsWithUnresolvedCompensation(@Param("resultCodes") Collection<String> resultCodes);

    /** 결과 코드가 resultCode인 기록이 minCount번 이상 남은 주문 ID (정리 최대 횟수를 넘겨 대상에서 뺄 주문) */
    @Query("select l.order.id from PaymentLog l where l.resultCode = :resultCode"
            + " group by l.order.id having count(l) >= :minCount")
    List<Long> findOrderIdsWithResultCodeCountAtLeast(@Param("resultCode") String resultCode,
                                                      @Param("minCount") long minCount);

    /** 이 주문에 결과 코드가 resultCode인 기록 수 */
    long countByOrderIdAndResultCode(Long orderId, String resultCode);

    /** 이벤트가 minCount번 이상 남은 주문 상품 ID (자동 환불 최대 횟수를 넘겨 대상에서 뺄 상품) */
    @Query("select l.orderItemId from PaymentLog l where l.orderItemId is not null and l.event = :event"
            + " group by l.orderItemId having count(l) >= :minCount")
    List<Long> findOrderItemIdsWithEventCountAtLeast(@Param("event") PaymentEvent event,
                                                     @Param("minCount") long minCount);
}
