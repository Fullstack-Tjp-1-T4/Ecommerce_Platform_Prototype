package com.shop.domain.order.customs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.domain.order.entity.Order;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** 운영 구성(공개키만 있음): 주문 생성·조회는 그대로 되고 원문 읽기만 실패한다 */
@TestPropertySource(properties = "app.customs-code.private-key=")
class CustomsCodePublicKeyOnlyIntegrationTest extends CustomsCodeOrderIntegrationTest {

    @Test
    void revealFailsWithClearMessage() throws Exception {
        createOrder(CODE);
        Order order = orderRepository.findAll().get(0);
        assertThat(order.getMaskedCustomsCode()).isEqualTo(MASKED);
        assertRevealFails(order);
    }

    @Override
    void assertReveals(Order order) {
        assertRevealFails(order);
    }

    private void assertRevealFails(Order order) {
        assertThatThrownBy(() -> order.revealCustomsCode(customsCodeDecryptor))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CUSTOMS_CODE_PRIVATE_KEY")
                .hasMessageNotContaining(CODE);
    }
}
