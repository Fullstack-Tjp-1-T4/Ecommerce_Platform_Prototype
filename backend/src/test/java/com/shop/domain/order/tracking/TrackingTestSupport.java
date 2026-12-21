package com.shop.domain.order.tracking;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 운송장 관리자 API 통합 테스트 공통 준비: 관리자·구매자 2명, 공동구매 A·B, 주문 만들기와 요청 도우미.
 * 공동구매·주문 상태는 결제·마감 흐름을 거치지 않고 DB 값으로 맞춘다 (운송장 API만 확인하므로).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class TrackingTestSupport {

    static final String PASSWORD = "password123";
    /** 로그에 남으면 안 되는 수령인 정보 */
    static final String RECEIVER_NAME = "김수령";
    static final String RECEIVER_PHONE = "010-9876-5432";
    static final String ADDRESS = "서울시 강남구 테헤란로 123 운송장아파트 101동";
    private static final AtomicInteger ORDER_SEQ = new AtomicInteger();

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
    Member other;
    String adminToken;
    String myToken;
    String otherToken;
    GroupBuy groupBuyA;
    GroupBuy groupBuyB;

    @BeforeEach
    void setUpTracking() throws Exception {
        cleanUp();
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        me = memberRepository.save(Member.createUser("me@test.com", passwordEncoder.encode(PASSWORD),
                "나", "내닉네임", "010-1111-1111"));
        other = memberRepository.save(Member.createUser("other@test.com", passwordEncoder.encode(PASSWORD),
                "다른사람", "다른닉", "010-2222-2222"));
        adminToken = login("admin@test.com");
        myToken = login("me@test.com");
        otherToken = login("other@test.com");
        Category category = categoryRepository.save(Category.create("피규어"));
        groupBuyA = groupBuy(productRepository.save(Product.create(category, "건담", "설명", null, ItemCondition.NEW)));
        groupBuyB = groupBuy(productRepository.save(Product.create(category, "자쿠", "설명", null, ItemCondition.NEW)));
    }

    @AfterEach
    void tearDownTracking() {
        cleanUp();
    }

    // ---- 준비 ----

    private GroupBuy groupBuy(Product product) {
        return groupBuyRepository.save(GroupBuy.create(product, "일본", 45_000, 180_000, 38_000,
                new ShippingFeeTiers(12_000, 12_000, 9_000), 10, 900, 9,
                LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(10)));
    }

    /** 공동구매 상태·배송 단계를 DB 값으로 맞춘다 (예: SUCCESS, READY) */
    void setGroupBuy(GroupBuy groupBuy, String status, String shippingStatus) {
        jdbcTemplate.update("update group_buy set status = ?, shipping_status = ? where group_buy_id = ?",
                status, shippingStatus, groupBuy.getId());
    }

    /** 주문을 만들고 상태를 맞춘다. 공동구매마다 한 줄씩. 반환값은 orderId */
    Long order(Member member, OrderStatus status, GroupBuy... groupBuys) {
        Long orderId = transactionTemplate.execute(s -> {
            Member owner = memberRepository.findById(member.getId()).orElseThrow();
            Order order = Order.create(owner, "TRACKING-" + ORDER_SEQ.incrementAndGet(), RECEIVER_NAME,
                    RECEIVER_PHONE, ADDRESS);
            for (GroupBuy groupBuy : groupBuys) {
                order.addItem(groupBuyRepository.findById(groupBuy.getId()).orElseThrow(), 1, 12_000);
            }
            return orderRepository.save(order).getId();
        });
        jdbcTemplate.update("update orders set status = ? where order_id = ?", status.name(), orderId);
        return orderId;
    }

    /** 주문 하나에 한 줄인 주문을 만들고 그 orderItemId를 돌려준다 */
    Long orderItem(Member member, OrderStatus status, GroupBuy groupBuy) {
        return itemIds(order(member, status, groupBuy)).get(0);
    }

    List<Long> itemIds(Long orderId) {
        return jdbcTemplate.queryForList(
                "select order_item_id from order_item where order_id = ? order by order_item_id", Long.class, orderId);
    }

    void cancelItem(Long orderItemId) {
        jdbcTemplate.update("update order_item set status = 'CANCELED' where order_item_id = ?", orderItemId);
    }

    Map<String, Object> trackingInDb(Long orderItemId) {
        return jdbcTemplate.queryForMap("select carrier, tracking_number, tracking_updated_at from order_item"
                + " where order_item_id = ?", orderItemId);
    }

    static Map<String, Object> row(Object orderItemId, Object carrier, Object trackingNumber) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("orderItemId", orderItemId);
        row.put("carrier", carrier);
        row.put("trackingNumber", trackingNumber);
        return row;
    }

    // ---- 요청 ----

    ResultActions registerTrackings(String token, Long groupBuyId, List<Map<String, Object>> rows) throws Exception {
        return registerTrackingsRaw(token, groupBuyId, objectMapper.writeValueAsString(Map.of("items", rows)));
    }

    ResultActions registerTrackingsRaw(String token, Long groupBuyId, String body) throws Exception {
        return perform(put("/api/admin/group-buys/{id}/trackings", groupBuyId)
                .contentType(MediaType.APPLICATION_JSON).content(body), token);
    }

    ResultActions deleteTracking(String token, Long groupBuyId, Long orderItemId) throws Exception {
        return perform(delete("/api/admin/group-buys/{id}/order-items/{orderItemId}/tracking", groupBuyId,
                orderItemId), token);
    }

    ResultActions getShipments(String token, Long groupBuyId, String query) throws Exception {
        return perform(get("/api/admin/group-buys/{id}/shipments" + query, groupBuyId), token);
    }

    ResultActions getOrder(String token, Long orderId) throws Exception {
        return perform(get("/api/orders/{id}", orderId), token);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, String token) throws Exception {
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    JsonNode data(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).get("data");
    }

    static List<Long> orderItemIds(JsonNode rows) {
        List<Long> ids = new ArrayList<>();
        rows.forEach(row -> ids.add(row.get("orderItemId").asLong()));
        return ids;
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
    void cleanUp() {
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
