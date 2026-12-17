package com.shop.domain.order.customs;

import com.shop.domain.order.exception.OrderErrorCode;
import com.shop.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 주문 생성 때 개인통관고유부호를 받을지 판단한다. 형식 검사는 OrderCreateRequest의 @Pattern이 먼저 한다. */
@Component
@RequiredArgsConstructor
public class CustomsCodePolicy {

    private final CustomsCodeOrderProperties properties;

    /** 정규화된 통관부호를 그대로 돌려준다. 필수 설정인데 없으면 ORDER_010(400) */
    public String resolve(String normalizedCustomsCode) {
        if (normalizedCustomsCode == null && properties.customsCodeRequired()) {
            throw new CustomException(OrderErrorCode.CUSTOMS_CODE_REQUIRED);
        }
        return normalizedCustomsCode;
    }
}
