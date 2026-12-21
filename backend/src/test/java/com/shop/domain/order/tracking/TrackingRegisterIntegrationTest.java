package com.shop.domain.order.tracking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.shop.domain.order.entity.OrderStatus;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * 운송장 일괄 등록·수정 PUT /api/admin/group-buys/{groupBuyId}/trackings,
 * 삭제 DELETE /api/admin/group-buys/{groupBuyId}/order-items/{orderItemId}/tracking 통합 테스트
 */
@ExtendWith(OutputCaptureExtension.class)
class TrackingRegisterIntegrationTest extends TrackingTestSupport {

    private static final String CJ_URL = "https://trace.cjlogistics.com/next/tracking.html?wblNo=";

    Long myOrderId;
    Long myItem;
    Long otherItem;

    @BeforeEach
    void setUp() {
        setGroupBuy(groupBuyA, "SUCCESS", "READY");
        myOrderId = order(me, OrderStatus.PAID, groupBuyA);
        myItem = itemIds(myOrderId).get(0);
        otherItem = orderItem(other, OrderStatus.PAID, groupBuyA);
    }

    @Test
    @DisplayName("1. 일괄 등록 → 200, 등록한 줄·남은 수 응답, 구매자 주문 상세 items에 carrier·carrierName·trackingNumber·trackingUrl")
    void register() throws Exception {
        JsonNode data = data(registerTrackings(adminToken, groupBuyA.getId(), List.of(
                row(myItem, "CJ_LOGISTICS", "601234567890"),
                row(otherItem, "HANJIN", "512345678901"))));

        assertThat(orderItemIds(data.get("updated"))).containsExactly(myItem, otherItem);
        assertThat(data.at("/updated/0/carrierName").asText()).isEqualTo("CJ대한통운");
        assertThat(data.at("/updated/0/trackingUrl").asText()).isEqualTo(CJ_URL + "601234567890");
        assertThat(data.get("missingTrackingCount").asLong()).isZero();

        JsonNode item = data(getOrder(myToken, myOrderId)).at("/items/0");
        assertThat(item.get("carrier").asText()).isEqualTo("CJ_LOGISTICS");
        assertThat(item.get("carrierName").asText()).isEqualTo("CJ대한통운");
        assertThat(item.get("trackingNumber").asText()).isEqualTo("601234567890");
        assertThat(item.get("trackingUrl").asText()).isEqualTo(CJ_URL + "601234567890");
    }

    @Test
    @DisplayName("2. 하이픈·공백이 섞인 번호는 숫자만 저장되고 링크에도 숫자만 들어간다")
    void normalizesNumber() throws Exception {
        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(myItem, "CJ_LOGISTICS", " 6012-3456 7890 ")))
                .andExpect(status().isOk());

        assertThat(trackingInDb(myItem).get("tracking_number")).isEqualTo("601234567890");
        assertThat(data(getOrder(myToken, myOrderId)).at("/items/0/trackingUrl").asText())
                .isEqualTo(CJ_URL + "601234567890");
    }

    @Test
    @DisplayName("3. 같은 줄을 다시 보내면 덮어쓰고 tracking_updated_at이 바뀐다. 보내지 않은 줄은 그대로")
    void overwrite() throws Exception {
        registerTrackings(adminToken, groupBuyA.getId(), List.of(
                row(myItem, "CJ_LOGISTICS", "601234567890"), row(otherItem, "CJ_LOGISTICS", "601234567891")))
                .andExpect(status().isOk());
        Timestamp firstUpdatedAt = (Timestamp) trackingInDb(myItem).get("tracking_updated_at");
        Thread.sleep(20);

        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(myItem, "HANJIN", "512345678901")))
                .andExpect(status().isOk());

        Map<String, Object> mine = trackingInDb(myItem);
        assertThat(mine.get("carrier")).isEqualTo("HANJIN");
        assertThat(mine.get("tracking_number")).isEqualTo("512345678901");
        assertThat((Timestamp) mine.get("tracking_updated_at")).isAfter(firstUpdatedAt);
        assertThat(trackingInDb(otherItem).get("tracking_number")).isEqualTo("601234567891");
    }

    @Test
    @DisplayName("4. 같은 번호를 여러 줄에 넣을 수 있다 (합포장)")
    void sameNumberOnManyRows() throws Exception {
        Long secondOrderItem = orderItem(me, OrderStatus.PAID, groupBuyA);

        registerTrackings(adminToken, groupBuyA.getId(), List.of(
                row(myItem, "CJ_LOGISTICS", "601234567890"), row(secondOrderItem, "CJ_LOGISTICS", "601234567890")))
                .andExpect(status().isOk());

        assertThat(trackingInDb(myItem).get("tracking_number")).isEqualTo("601234567890");
        assertThat(trackingInDb(secondOrderItem).get("tracking_number")).isEqualTo("601234567890");
    }

    @Test
    @DisplayName("4-1. 조회 주소가 없는 택배사(CU 편의점택배)도 등록된다: 이름·번호는 있고 trackingUrl만 null")
    void carrierWithoutUrl() throws Exception {
        JsonNode data = data(registerTrackings(adminToken, groupBuyA.getId(),
                List.of(row(myItem, "CU_POST", "363012345678"))));

        assertThat(data.at("/updated/0/carrierName").asText()).isEqualTo("CU 편의점택배");
        assertThat(data.at("/updated/0/trackingNumber").asText()).isEqualTo("363012345678");
        assertThat(data.at("/updated/0/trackingUrl").isNull()).isTrue();
        JsonNode item = data(getOrder(myToken, myOrderId)).at("/items/0");
        assertThat(item.get("trackingNumber").asText()).isEqualTo("363012345678");
        assertThat(item.get("trackingUrl").isNull()).isTrue();
    }

    @Test
    @DisplayName("5. 삭제 → 택배사·번호 null, 시각은 남음, 구매자 응답도 null. 이미 없으면 다시 지워도 200")
    void delete() throws Exception {
        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(myItem, "CJ_LOGISTICS", "601234567890")))
                .andExpect(status().isOk());

        JsonNode data = data(deleteTracking(adminToken, groupBuyA.getId(), myItem));

        assertThat(data.get("orderItemId").asLong()).isEqualTo(myItem);
        assertThat(data.get("trackingNumber").isNull()).isTrue();
        Map<String, Object> inDb = trackingInDb(myItem);
        assertThat(inDb.get("carrier")).isNull();
        assertThat(inDb.get("tracking_number")).isNull();
        assertThat(inDb.get("tracking_updated_at")).isNotNull();
        assertThat(data(getOrder(myToken, myOrderId)).at("/items/0/trackingNumber").isNull()).isTrue();
        deleteTracking(adminToken, groupBuyA.getId(), myItem).andExpect(status().isOk());
    }

    @Test
    @DisplayName("6. 장바구니 주문(공동구매 A·B): A에 등록해도 B 줄은 null, B 줄을 A로 보내면 404 ORDER_012")
    void cartOrder() throws Exception {
        setGroupBuy(groupBuyB, "SUCCESS", "READY");
        Long cartOrderId = order(me, OrderStatus.PAID, groupBuyA, groupBuyB);
        List<Long> items = itemIds(cartOrderId);

        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(items.get(0), "CJ_LOGISTICS", "601234567890")))
                .andExpect(status().isOk());
        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(items.get(1), "CJ_LOGISTICS", "601234567890")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_012"));

        JsonNode orderItems = data(getOrder(myToken, cartOrderId)).get("items");
        assertThat(orderItems.get(0).get("trackingNumber").asText()).isEqualTo("601234567890");
        assertThat(orderItems.get(1).get("trackingNumber").isNull()).isTrue();
    }

    @Test
    @DisplayName("7. 공동구매 OPEN·FAILED·SUCCESS+NONE → 409 ORDER_011, SUCCESS+READY·SHIPPING·DELIVERED → 200")
    void groupBuyStates() throws Exception {
        for (String[] state : new String[][] {{"OPEN", "NONE"}, {"FAILED", "NONE"}, {"SUCCESS", "NONE"}}) {
            setGroupBuy(groupBuyA, state[0], state[1]);
            registerTrackings(adminToken, groupBuyA.getId(), List.of(row(myItem, "CJ_LOGISTICS", "601234567890")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ORDER_011"))
                    .andExpect(jsonPath("$.message").value(containsString(state[0])));
            deleteTracking(adminToken, groupBuyA.getId(), myItem)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ORDER_011"));
        }
        assertThat(trackingInDb(myItem).get("tracking_number")).isNull();

        for (String shipping : List.of("READY", "SHIPPING", "DELIVERED")) {
            setGroupBuy(groupBuyA, "SUCCESS", shipping);
            registerTrackings(adminToken, groupBuyA.getId(), List.of(row(myItem, "CJ_LOGISTICS", "60123456789")))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("8. 취소된 줄·PENDING·FAILED·CANCELED 주문 → 409 ORDER_011 (몇 번째 줄인지 포함), CONFIRMED 주문은 200")
    void itemAndOrderStates() throws Exception {
        cancelItem(otherItem);
        List<Long> blocked = List.of(otherItem,
                orderItem(me, OrderStatus.PENDING, groupBuyA),
                orderItem(me, OrderStatus.FAILED, groupBuyA),
                orderItem(me, OrderStatus.CANCELED, groupBuyA));

        for (Long blockedItem : blocked) {
            registerTrackings(adminToken, groupBuyA.getId(), List.of(
                    row(myItem, "CJ_LOGISTICS", "601234567890"), row(blockedItem, "CJ_LOGISTICS", "601234567891")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ORDER_011"))
                    .andExpect(jsonPath("$.message").value(containsString("items[1] (orderItemId=" + blockedItem + ")")));
        }
        Long confirmed = orderItem(me, OrderStatus.CONFIRMED, groupBuyA);
        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(confirmed, "LOGEN", "12345678901")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("9. 없는 orderItemId·다른 공동구매의 줄 → 404 ORDER_012, 없는 공동구매 → 404 GROUP_BUY_001")
    void notFound() throws Exception {
        setGroupBuy(groupBuyB, "SUCCESS", "READY");
        Long itemOfB = orderItem(me, OrderStatus.PAID, groupBuyB);

        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(999_999L, "CJ_LOGISTICS", "601234567890")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_012"))
                .andExpect(jsonPath("$.message").value(containsString("items[0] (orderItemId=999999)")));
        deleteTracking(adminToken, groupBuyA.getId(), itemOfB)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_012"));
        deleteTracking(adminToken, groupBuyA.getId(), 999_999L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_012"));
        registerTrackings(adminToken, 999_999L, List.of(row(myItem, "CJ_LOGISTICS", "601234567890")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_001"));
        deleteTracking(adminToken, 999_999L, myItem)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_001"));
    }

    @Test
    @DisplayName("10. 한 줄이라도 틀리면 아무것도 저장하지 않는다 (앞의 올바른 줄도 null 그대로)")
    void allOrNothing() throws Exception {
        cancelItem(otherItem);
        registerTrackings(adminToken, groupBuyA.getId(), List.of(
                row(myItem, "CJ_LOGISTICS", "601234567890"), row(otherItem, "CJ_LOGISTICS", "601234567891")))
                .andExpect(status().isConflict());
        registerTrackings(adminToken, groupBuyA.getId(), List.of(
                row(myItem, "CJ_LOGISTICS", "601234567890"), row(999_999L, "CJ_LOGISTICS", "601234567891")))
                .andExpect(status().isNotFound());
        registerTrackings(adminToken, groupBuyA.getId(), List.of(
                row(myItem, "CJ_LOGISTICS", "601234567890"), row(otherItem, "CJ_LOGISTICS", "abc")))
                .andExpect(status().isBadRequest());

        Map<String, Object> inDb = trackingInDb(myItem);
        assertThat(inDb.get("carrier")).isNull();
        assertThat(inDb.get("tracking_number")).isNull();
        assertThat(inDb.get("tracking_updated_at")).isNull();
    }

    @Test
    @DisplayName("11. 입력값 오류 → 400 COMMON_001 (문자·8자리·15자리·택배사 없음·없는 택배사·번호 없음·id 중복·빈 목록·1001줄)")
    void invalidInput() throws Exception {
        Object[][] badRows = {
                {"12345abc6789", "CJ_LOGISTICS", "items[1].trackingNumber"},
                {"12345678", "CJ_LOGISTICS", "items[1].trackingNumber"},
                {"123456789012345", "CJ_LOGISTICS", "items[1].trackingNumber"},
                {"601234567890", null, "items[1].carrier"},
                {null, "CJ_LOGISTICS", "items[1].trackingNumber"},
        };
        for (Object[] bad : badRows) {
            registerTrackings(adminToken, groupBuyA.getId(), List.of(
                    row(myItem, "CJ_LOGISTICS", "601234567890"), row(otherItem, bad[1], bad[0])))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_001"))
                    .andExpect(jsonPath("$.message").value(containsString((String) bad[2])));
        }
        // 없는 택배사 값은 JSON 읽기 단계에서 막혀 줄 번호 없이 공통 메시지
        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(myItem, "FOO_EXPRESS", "601234567890")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        registerTrackings(adminToken, groupBuyA.getId(), List.of(
                row(myItem, "CJ_LOGISTICS", "601234567890"), row(myItem, "HANJIN", "512345678901")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value(containsString("items[1].orderItemId")));
        registerTrackingsRaw(adminToken, groupBuyA.getId(), "{\"items\":[]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        registerTrackingsRaw(adminToken, groupBuyA.getId(), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        List<Map<String, Object>> tooMany = new ArrayList<>();
        for (long i = 1; i <= 1001; i++) {
            tooMany.add(row(i, "CJ_LOGISTICS", "601234567890"));
        }
        registerTrackings(adminToken, groupBuyA.getId(), tooMany)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value(containsString("1000")));

        assertThat(trackingInDb(myItem).get("tracking_number")).isNull();
    }

    @Test
    @DisplayName("12. 등록·삭제해도 공동구매 배송 단계는 바뀌지 않는다")
    void shippingStatusUnchanged() throws Exception {
        registerTrackings(adminToken, groupBuyA.getId(), List.of(
                row(myItem, "CJ_LOGISTICS", "601234567890"), row(otherItem, "CJ_LOGISTICS", "601234567891")))
                .andExpect(status().isOk());
        assertThat(shippingStatusOf(groupBuyA.getId())).isEqualTo("READY");

        deleteTracking(adminToken, groupBuyA.getId(), myItem).andExpect(status().isOk());
        assertThat(shippingStatusOf(groupBuyA.getId())).isEqualTo("READY");
    }

    @Test
    @DisplayName("13. 일반 회원 403 AUTH_004, 로그인 안 함 401 AUTH_005 (등록·삭제 모두, 아무것도 안 바뀜)")
    void adminOnly() throws Exception {
        List<Map<String, Object>> rows = List.of(row(myItem, "CJ_LOGISTICS", "601234567890"));

        registerTrackings(myToken, groupBuyA.getId(), rows)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        registerTrackings(null, groupBuyA.getId(), rows)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
        deleteTracking(myToken, groupBuyA.getId(), myItem)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        deleteTracking(null, groupBuyA.getId(), myItem)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));

        assertThat(trackingInDb(myItem).get("tracking_number")).isNull();
    }

    @Test
    @DisplayName("14. 변경 로그에는 orderItemId·택배사·운송장 번호만, 수령인 이름·연락처·주소는 남지 않는다")
    void logHasNoReceiverInfo(CapturedOutput output) throws Exception {
        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(myItem, "CJ_LOGISTICS", "601234567890")))
                .andExpect(status().isOk());
        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(myItem, "HANJIN", "512345678901")))
                .andExpect(status().isOk());
        deleteTracking(adminToken, groupBuyA.getId(), myItem).andExpect(status().isOk());

        String logs = output.getAll();
        assertThat(logs).contains("운송장 등록: orderItemId=" + myItem + ", carrier=null -> CJ_LOGISTICS",
                "trackingNumber=null -> 601234567890", "carrier=CJ_LOGISTICS -> HANJIN",
                "trackingNumber=601234567890 -> 512345678901",
                "운송장 삭제: orderItemId=" + myItem + ", carrier=HANJIN, trackingNumber=512345678901");
        assertThat(logs).doesNotContain(RECEIVER_NAME, ADDRESS, "테헤란로", "9876-5432", "98765432");
    }

    private String shippingStatusOf(Long groupBuyId) {
        return jdbcTemplate.queryForObject("select shipping_status from group_buy where group_buy_id = ?",
                String.class, groupBuyId);
    }
}
