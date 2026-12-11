package com.shop.domain.payment.repository;

import com.shop.domain.payment.entity.PaymentEvent;
import com.shop.domain.payment.entity.PaymentLog;
import java.time.LocalDateTime;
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

    /** 이벤트가 minCount번 이상 남은 주문 상품 ID (자동 환불 최대 횟수를 넘겨 대상에서 뺄 상품) */
    @Query("select l.orderItemId from PaymentLog l where l.orderItemId is not null and l.event = :event"
            + " group by l.orderItemId having count(l) >= :minCount")
    List<Long> findOrderItemIdsWithEventCountAtLeast(@Param("event") PaymentEvent event,
                                                     @Param("minCount") long minCount);
}
