package com.shop.domain.payment.repository;

import com.shop.domain.payment.entity.PaymentEvent;
import com.shop.domain.payment.entity.PaymentLog;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentLogRepository extends JpaRepository<PaymentLog, Long> {

    List<PaymentLog> findByOrderIdOrderByIdAsc(Long orderId);

    /** 이 주문에 기준 시각 이후 남은 이벤트가 있는지 (자동 환불 재시도 간격 조절용) */
    boolean existsByOrderIdAndEventAndCreatedAtAfter(Long orderId, PaymentEvent event, LocalDateTime after);
}
