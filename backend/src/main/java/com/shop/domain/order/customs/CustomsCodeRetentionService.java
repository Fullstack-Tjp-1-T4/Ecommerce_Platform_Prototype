package com.shop.domain.order.customs;

import com.shop.domain.order.repository.OrderRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 보관 기간이 지난 개인통관고유부호(암호문과 마스킹 값)를 null로 지운다. (개인정보처리방침: 배송 완료 30일 후 삭제)
 * - 취소(CANCELED)·승인 실패(FAILED) 주문: 통관에 쓰이지 않으므로 다음 실행 때 바로
 * - 결제 완료(PAID)·구매 확정(CONFIRMED) 주문: 남은(취소되지 않은) 상품의 공동구매가 모두 배송 완료되고,
 *   그중 가장 늦은 배송 완료 시각(deliveredAt) + 보관 기간이 지났을 때
 * - 결제 대기(PENDING)는 그대로 둔다 (정리 스케줄러가 FAILED·CANCELED로 바꾸면 그다음 실행에서 지워진다)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomsCodeRetentionService {

    private static final int CHUNK_SIZE = 500;

    private final OrderRepository orderRepository;
    private final CustomsCodeOrderProperties properties;

    /** 지운 주문 수 */
    @Transactional
    public int purgeExpired(LocalDateTime now) {
        LocalDateTime deliveredBefore = now.minus(properties.customsCodeRetention().period());
        List<Long> ids = orderRepository.findCustomsCodePurgeTargetIds(deliveredBefore);
        for (int from = 0; from < ids.size(); from += CHUNK_SIZE) {
            orderRepository.clearCustomsCode(ids.subList(from, Math.min(from + CHUNK_SIZE, ids.size())));
        }
        if (!ids.isEmpty()) {
            log.info("[개인통관고유부호] 보관 기간이 지난 주문 {}건의 통관부호를 지웠습니다.", ids.size());
        }
        return ids.size();
    }
}
