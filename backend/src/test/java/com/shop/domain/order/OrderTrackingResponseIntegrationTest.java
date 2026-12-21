package com.shop.domain.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 주문 상품 응답의 운송장 필드 (carrier·carrierName·trackingNumber·trackingUrl):
 * 내 주문 목록(GET /api/orders/me)과 주문 상세(GET /api/orders/{orderId})의 items.
 * 운송장 값은 등록 API 없이 DB에 직접 넣어 응답만 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderTrackingResponseIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final String CJ_URL = "https://trace.cjlogistics.com/next/tracking.html?wblNo=601234567890";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired MemberRepository memberRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired GroupBuyRepository groupBuyRepository;
    @Autowired OrderRepository orderRepository;

    Member me;
    String myToken;
    String otherToken;
    GroupBuy groupBuyA;
    GroupBuy groupBuyB;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        me = memberRepository.save(Member.createUser("me@test.com", passwordEncoder.encode(PASSWORD),
                "나", "내닉네임", "010-1111-1111"));
        memberRepository.save(Member.createUser("other@test.com", passwordEncoder.encode(PASSWORD),
                "다른사람", "다른닉", "010-2222-2222"));
        myToken = login("me@test.com");
        otherToken = login("other@test.com");
        Category category = categoryRepository.save(Category.create("피규어"));
        groupBuyA = groupBuy(productRepository.save(Product.create(category, "건담", "설명", null, ItemCondition.NEW)));
        groupBuyB = groupBuy(productRepository.save(Product.create(category, "자쿠", "설명", null, ItemCondition.NEW)));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 운송장 등록 전: 목록·상세 items의 carrier·carrierName·trackingNumber·trackingUrl 모두 null (필드는 있음)")
    void beforeRegistration() throws Exception {
        Long orderId = paidOrder(groupBuyA);

        JsonNode listItem = data(getMyOrders(myToken)).at("/content/0/items/0");
        JsonNode detailItem = data(getOrder(myToken, orderId)).at("/items/0");

        for (JsonNode item : List.of(listItem, detailItem)) {
            for (String field : List.of("carrier", "carrierName", "trackingNumber", "trackingUrl")) {
                assertThat(item.has(field)).as(field + " 필드").isTrue();
                assertThat(item.get(field).isNull()).as(field + " 값").isTrue();
            }
        }
    }

    @Test
    @DisplayName("2. 운송장 등록 후: 목록·상세 items에 택배사 코드·이름·번호·조회 링크가 나온다")
    void afterRegistration() throws Exception {
        Long orderId = paidOrder(groupBuyA);
        setTracking(itemIds(orderId).get(0), "CJ_LOGISTICS", "601234567890");

        JsonNode listItem = data(getMyOrders(myToken)).at("/content/0/items/0");
        JsonNode detailItem = data(getOrder(myToken, orderId)).at("/items/0");

        for (JsonNode item : List.of(listItem, detailItem)) {
            assertThat(item.get("carrier").asText()).isEqualTo("CJ_LOGISTICS");
            assertThat(item.get("carrierName").asText()).isEqualTo("CJ대한통운");
            assertThat(item.get("trackingNumber").asText()).isEqualTo("601234567890");
            assertThat(item.get("trackingUrl").asText()).isEqualTo(CJ_URL);
        }
    }

    @Test
    @DisplayName("2-1. 조회 주소가 없는 택배사(CU 편의점택배): 택배사 이름·번호는 나오고 trackingUrl만 null")
    void carrierWithoutUrl() throws Exception {
        Long orderId = paidOrder(groupBuyA);
        setTracking(itemIds(orderId).get(0), "CU_POST", "363012345678");

        JsonNode item = data(getOrder(myToken, orderId)).at("/items/0");

        assertThat(item.get("carrier").asText()).isEqualTo("CU_POST");
        assertThat(item.get("carrierName").asText()).isEqualTo("CU 편의점택배");
        assertThat(item.get("trackingNumber").asText()).isEqualTo("363012345678");
        assertThat(item.get("trackingUrl").isNull()).isTrue();
    }

    @Test
    @DisplayName("3. 장바구니 주문(공동구매 2개): 한 줄에만 등록하면 다른 줄은 null")
    void cartOrderPerItem() throws Exception {
        Long orderId = paidOrder(groupBuyA, groupBuyB);
        List<Long> itemIds = itemIds(orderId);
        setTracking(itemIds.get(0), "HANJIN", "512345678901");

        JsonNode items = data(getOrder(myToken, orderId)).get("items");

        assertThat(items.get(0).get("carrier").asText()).isEqualTo("HANJIN");
        assertThat(items.get(0).get("trackingUrl").asText()).contains("512345678901");
        assertThat(items.get(1).get("carrier").isNull()).isTrue();
        assertThat(items.get(1).get("trackingNumber").isNull()).isTrue();
        assertThat(items.get(1).get("trackingUrl").isNull()).isTrue();
    }

    @Test
    @DisplayName("4. 취소·환불된 주문 상품은 DB에 운송장이 있어도 응답에서 숨긴다 (null)")
    void canceledItemHidesTracking() throws Exception {
        Long orderId = paidOrder(groupBuyA, groupBuyB);
        List<Long> itemIds = itemIds(orderId);
        setTracking(itemIds.get(0), "CJ_LOGISTICS", "601234567890");
        setTracking(itemIds.get(1), "CJ_LOGISTICS", "601234567890");
        jdbcTemplate.update("update order_item set status = 'CANCELED' where order_item_id = ?", itemIds.get(1));

        JsonNode items = data(getOrder(myToken, orderId)).get("items");

        assertThat(items.get(0).get("trackingNumber").asText()).isEqualTo("601234567890");
        assertThat(items.get(1).get("status").asText()).isEqualTo("CANCELED");
        for (String field : List.of("carrier", "carrierName", "trackingNumber", "trackingUrl")) {
            assertThat(items.get(1).get(field).isNull()).as(field).isTrue();
        }
    }

    @Test
    @DisplayName("5. 본인 주문에서만 보인다: 다른 회원은 상세 403 ORDER_004, 목록에도 나오지 않음")
    void onlyOwner() throws Exception {
        Long orderId = paidOrder(groupBuyA);
        setTracking(itemIds(orderId).get(0), "CJ_LOGISTICS", "601234567890");

        getOrder(otherToken, orderId)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORDER_004"));
        assertThat(data(getMyOrders(otherToken)).get("content")).isEmpty();
    }

    // ---- 준비 ----

    private GroupBuy groupBuy(Product product) {
        return groupBuyRepository.save(GroupBuy.create(product, "일본", 45_000, 180_000, 38_000,
                new ShippingFeeTiers(12_000, 12_000, 9_000), 10, 900, 9,
                LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(10)));
    }

    /** 결제 완료(PAID) 주문. 공동구매마다 한 줄씩 */
    private Long paidOrder(GroupBuy... groupBuys) {
        return transactionTemplate.execute(s -> {
            Member owner = memberRepository.findById(me.getId()).orElseThrow();
            Order order = Order.create(owner, "TRACKING-" + System.nanoTime(), "받는분", "010-0000-0000", "서울");
            for (GroupBuy groupBuy : groupBuys) {
                order.addItem(groupBuyRepository.findById(groupBuy.getId()).orElseThrow(), 1, 12_000);
            }
            order.markPaid();
            return orderRepository.save(order).getId();
        });
    }

    private List<Long> itemIds(Long orderId) {
        return jdbcTemplate.queryForList(
                "select order_item_id from order_item where order_id = ? order by order_item_id", Long.class, orderId);
    }

    private void setTracking(Long orderItemId, String carrier, String trackingNumber) {
        jdbcTemplate.update("update order_item set carrier = ?, tracking_number = ?, tracking_updated_at = ?"
                + " where order_item_id = ?", carrier, trackingNumber, LocalDateTime.now(), orderItemId);
    }

    private ResultActions getMyOrders(String token) throws Exception {
        return mockMvc.perform(get("/api/orders/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions getOrder(String token, Long orderId) throws Exception {
        return mockMvc.perform(get("/api/orders/{id}", orderId).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private JsonNode data(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).get("data");
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    /** FK 순서대로 지운다 (다른 통합 테스트가 남긴 데이터도 함께) */
    private void cleanUp() {
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from payment_log");
        jdbcTemplate.update("delete from payment");
        jdbcTemplate.update("delete from order_item");
        jdbcTemplate.update("delete from orders");
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from product_image");
        jdbcTemplate.update("delete from group_buy");
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
