package com.shop.domain.order.customs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.TestPropertySource;

/** app.order.customs-code-required=true: 없으면 ORDER_010(400), 있으면 그대로 주문 */
@TestPropertySource(properties = "app.order.customs-code-required=true")
class CustomsCodeRequiredIntegrationTest extends CustomsCodeOrderIntegrationTest {

    @Test
    void missingIs400WhenRequired() throws Exception {
        createOrder(null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ORDER_010"))
                .andExpect(jsonPath("$.message").value("개인통관고유부호를 입력해 주세요."));
        assertThat(orderRepository.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @Override
    void blankMeansNotProvided(String code) throws Exception {
        createOrder(code)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ORDER_010"));
    }

    @Test
    @Override
    void missingIsOkWhileOptional() {
        // 필수 설정에서는 해당 없음 (missingIs400WhenRequired)
    }
}
