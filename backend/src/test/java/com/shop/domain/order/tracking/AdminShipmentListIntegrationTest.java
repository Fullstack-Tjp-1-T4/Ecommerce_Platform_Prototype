package com.shop.domain.order.tracking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.order.service.TrackingService;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 배송 대상 목록 GET /api/admin/group-buys/{groupBuyId}/shipments (관리자 운송장 입력 화면) 통합 테스트 */
class AdminShipmentListIntegrationTest extends TrackingTestSupport {

    @Autowired EntityManagerFactory entityManagerFactory;
    @Autowired TrackingService trackingService;

    @BeforeEach
    void setUp() {
        setGroupBuy(groupBuyA, "SUCCESS", "READY");
    }

    @AfterEach
    void tearDown() {
        statistics().setStatisticsEnabled(false);
    }

    @Test
    @DisplayName("1. 배송 대상(결제 완료·구매 확정 주문의 취소 안 된 줄)만 주문 상품 id 순으로, 수령인·운송장 필드와 남은 수")
    void listsTargetsOnly() throws Exception {
        Long paid = orderItem(me, OrderStatus.PAID, groupBuyA);
        Long confirmed = orderItem(other, OrderStatus.CONFIRMED, groupBuyA);
        Long canceledItem = orderItem(me, OrderStatus.PAID, groupBuyA);
        cancelItem(canceledItem);
        orderItem(me, OrderStatus.PENDING, groupBuyA);
        orderItem(me, OrderStatus.FAILED, groupBuyA);
        orderItem(me, OrderStatus.CANCELED, groupBuyA);
        orderItem(me, OrderStatus.PAID, groupBuyB);
        registerTrackings(adminToken, groupBuyA.getId(), List.of(row(paid, "CJ_LOGISTICS", "601234567890")))
                .andExpect(status().isOk());

        JsonNode data = data(getShipments(adminToken, groupBuyA.getId(), ""));

        JsonNode rows = data.at("/shipments/content");
        assertThat(orderItemIds(rows)).containsExactly(paid, confirmed);
        assertThat(data.get("missingTrackingCount").asLong()).isEqualTo(1);
        JsonNode first = rows.get(0);
        assertThat(first.get("orderStatus").asText()).isEqualTo("PAID");
        assertThat(first.get("itemStatus").asText()).isEqualTo("ORDERED");
        assertThat(first.get("quantity").asInt()).isEqualTo(1);
        assertThat(first.get("orderNumber").asText()).startsWith("TRACKING-");
        assertThat(first.get("receiverName").asText()).isEqualTo(RECEIVER_NAME);
        assertThat(first.get("receiverPhone").asText()).isEqualTo(RECEIVER_PHONE);
        assertThat(first.get("address").asText()).isEqualTo(ADDRESS);
        assertThat(first.get("carrier").asText()).isEqualTo("CJ_LOGISTICS");
        assertThat(first.get("carrierName").asText()).isEqualTo("CJ대한통운");
        assertThat(first.get("trackingNumber").asText()).isEqualTo("601234567890");
        assertThat(first.get("trackingUrl").asText()).endsWith("601234567890");
        assertThat(first.get("trackingUpdatedAt").isNull()).isFalse();
        assertThat(rows.get(1).get("orderStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(rows.get(1).get("trackingNumber").isNull()).isTrue();
    }

    @Test
    @DisplayName("2. 페이지: size=2로 5줄을 나눠 받고, 남은 수는 전체 기준")
    void paging() throws Exception {
        List<Long> items = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            items.add(orderItem(i % 2 == 0 ? me : other, OrderStatus.PAID, groupBuyA));
        }

        JsonNode page0 = data(getShipments(adminToken, groupBuyA.getId(), "?page=0&size=2"));
        JsonNode page2 = data(getShipments(adminToken, groupBuyA.getId(), "?page=2&size=2"));

        assertThat(orderItemIds(page0.at("/shipments/content"))).containsExactly(items.get(0), items.get(1));
        assertThat(page0.at("/shipments/totalElements").asLong()).isEqualTo(5);
        assertThat(page0.at("/shipments/hasNext").asBoolean()).isTrue();
        assertThat(orderItemIds(page2.at("/shipments/content"))).containsExactly(items.get(4));
        assertThat(page2.get("missingTrackingCount").asLong()).isEqualTo(5);
    }

    @Test
    @DisplayName("3. size 0·1001, page -1 → 400 COMMON_001, 없는 공동구매 → 404 GROUP_BUY_001")
    void invalidParams() throws Exception {
        for (String query : List.of("?size=0", "?size=1001", "?page=-1")) {
            getShipments(adminToken, groupBuyA.getId(), query)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_001"));
        }
        getShipments(adminToken, 999_999L, "")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GROUP_BUY_001"));
    }

    @Test
    @DisplayName("4. 배송 단계 NONE이어도 목록은 볼 수 있다 (입력 준비용)")
    void listBeforeReady() throws Exception {
        setGroupBuy(groupBuyA, "SUCCESS", "NONE");
        Long paid = orderItem(me, OrderStatus.PAID, groupBuyA);

        JsonNode data = data(getShipments(adminToken, groupBuyA.getId(), ""));

        assertThat(orderItemIds(data.at("/shipments/content"))).containsExactly(paid);
    }

    @Test
    @DisplayName("5. N+1 없음: 3줄이든 30줄이든 SQL 3번 (공동구매 확인 · 목록 · 남은 수, 한 페이지에 다 들어가 개수 쿼리는 생략)")
    void noNPlusOne() {
        for (int i = 0; i < 3; i++) {
            orderItem(me, OrderStatus.PAID, groupBuyA);
        }
        long small = countStatements();
        for (int i = 0; i < 27; i++) {
            orderItem(other, OrderStatus.PAID, groupBuyA);
        }
        long large = countStatements();

        assertThat(small).isEqualTo(3);
        assertThat(large).isEqualTo(small);
    }

    @Test
    @DisplayName("6. 일반 회원 403 AUTH_004, 로그인 안 함 401 AUTH_005 (수령인 정보가 있는 관리자 전용 목록)")
    void adminOnly() throws Exception {
        orderItem(me, OrderStatus.PAID, groupBuyA);

        getShipments(myToken, groupBuyA.getId(), "")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        getShipments(null, groupBuyA.getId(), "")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
    }

    private long countStatements() {
        Statistics statistics = statistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        int rows = trackingService.getShipments(groupBuyA.getId(), 0, 100).shipments().content().size();
        assertThat(rows).isPositive();
        assertThat(statistics.getEntityFetchCount()).as("LAZY 주문을 따로 불러온 횟수").isZero();
        return statistics.getPrepareStatementCount();
    }

    private Statistics statistics() {
        return entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    }
}
