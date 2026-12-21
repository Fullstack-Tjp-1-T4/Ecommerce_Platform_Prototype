package com.shop.domain.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.order.entity.Carrier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 택배사 목록과 조회 링크 만들기 */
class CarrierTest {

    @Test
    @DisplayName("1. 모든 택배사에 표시 이름이 있고, 링크는 https 주소에 번호가 들어가며 {n}이 남지 않는다 (조회 주소를 모르면 null)")
    void everyCarrierHasNameAndUrl() {
        for (Carrier carrier : Carrier.values()) {
            assertThat(carrier.getDisplayName()).as(carrier.name()).isNotBlank();
            String url = carrier.trackingUrl("601234567890");
            if (url != null) {
                assertThat(url).as(carrier.name()).startsWith("https://").contains("601234567890")
                        .doesNotContain("{n}");
            }
        }
    }

    @Test
    @DisplayName("2. {n} 자리에 운송장 번호가 들어간다 (CJ대한통운)")
    void replacesNumber() {
        assertThat(Carrier.CJ_LOGISTICS.trackingUrl("601234567890"))
                .isEqualTo("https://trace.cjlogistics.com/next/tracking.html?wblNo=601234567890");
        assertThat(Carrier.LOGEN.trackingUrl("12345678901"))
                .isEqualTo("https://www.ilogen.com/web/personal/trace/12345678901");
    }

    @Test
    @DisplayName("3. 조회 주소를 확인하지 못한 CU 편의점택배는 링크 null (나머지 7곳은 링크 있음)")
    void cuPostHasNoUrl() {
        assertThat(Carrier.CU_POST.getDisplayName()).isEqualTo("CU 편의점택배");
        assertThat(Carrier.CU_POST.trackingUrl("123456789012")).isNull();
        for (Carrier carrier : Carrier.values()) {
            if (carrier != Carrier.CU_POST) {
                assertThat(carrier.trackingUrl("123456789012")).as(carrier.name()).isNotNull();
            }
        }
    }

    @Test
    @DisplayName("4. 번호가 없거나 비어 있으면 링크도 null")
    void noNumberNoUrl() {
        assertThat(Carrier.CJ_LOGISTICS.trackingUrl(null)).isNull();
        assertThat(Carrier.CJ_LOGISTICS.trackingUrl(" ")).isNull();
    }
}
