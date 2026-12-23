package com.shop.domain.order.customs;

import com.shop.domain.order.repository.OrderRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 읽을 수 없는 개인통관고유부호("v2:"가 아닌 값)가 DB에 있는지 서버가 시작할 때 한 번 검사한다.
 * 있으면 ERROR 로그에 주문 id만 남긴다 (원문·암호문은 남기지 않는다).
 * 주문 조회·취소·환불까지 막히지 않도록 서버는 그대로 뜨고, 그 주문의 원문 읽기(Order.revealCustomsCode)만 실패한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CustomsCodeFormatChecker implements ApplicationRunner {

    private final OrderRepository orderRepository;

    @Override
    public void run(ApplicationArguments args) {
        check();
    }

    /** 읽을 수 없는 값이 있는 주문 id */
    public List<Long> check() {
        List<Long> orderIds = orderRepository.findUnsupportedCustomsCodeOrderIds();
        if (!orderIds.isEmpty()) {
            log.error("[개인통관고유부호] 지원하지 않는 형식(v2 아님)의 값이 있어 원문을 읽을 수 없습니다. 주문 {}건, id={}",
                    orderIds.size(), orderIds);
        }
        return orderIds;
    }
}
