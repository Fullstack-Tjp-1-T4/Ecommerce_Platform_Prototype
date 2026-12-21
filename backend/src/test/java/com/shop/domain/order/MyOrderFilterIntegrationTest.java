package com.shop.domain.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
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
import com.shop.domain.order.dto.OrderSummaryResponse;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.order.service.OrderService;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.global.response.PageResponse;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 내 주문 목록 GET /api/orders/me 의 status 필터(선택, 여러 개)와 size 최대 100 통합 테스트.
 * 주문 상태는 토스 결제·배송 흐름을 거치지 않고 DB 값으로 맞춘다 (목록 조회만 확인하므로).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MyOrderFilterIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final AtomicInteger ORDER_SEQ = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    GroupBuyRepository groupBuyRepository;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    OrderService orderService;

    @Autowired
    EntityManagerFactory entityManagerFactory;

    Member me;
    Member other;
    String myToken;
    GroupBuy groupBuy;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        me = memberRepository.save(Member.createUser("me@test.com", passwordEncoder.encode(PASSWORD),
                "나", "내닉네임", "010-1111-1111"));
        other = memberRepository.save(Member.createUser("other@test.com", passwordEncoder.encode(PASSWORD),
                "다른사람", "다른닉", "010-2222-2222"));
        myToken = login("me@test.com");
        Category category = categoryRepository.save(Category.create("피규어"));
        Product product = productRepository.save(Product.create(category, "건담", "설명", null, ItemCondition.NEW));
        groupBuy = groupBuyRepository.save(GroupBuy.create(product, "일본", 45_000, 180_000, 38_000,
                new ShippingFeeTiers(12_000, 12_000, 9_000), 10, 900, 9,
                LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(10)));
    }

    @AfterEach
    void tearDown() {
        statistics().setStatisticsEnabled(false);
        cleanUp();
    }

    @Test
    @DisplayName("1. 회귀: status 없이 부르면 예전처럼 모든 상태의 내 주문이 최근 순으로 나온다")
    void noStatusReturnsAll() throws Exception {
        List<Long> ids = oneOfEachStatus(me);
        oneOfEachStatus(other);

        JsonNode data = data(getMyOrders(""));

        List<Long> newestFirst = new ArrayList<>(ids);
        Collections.reverse(newestFirst);
        assertThat(orderIds(data)).containsExactlyElementsOf(newestFirst);
        assertThat(data.get("totalElements").asLong()).isEqualTo(5);
        assertThat(data.get("hasNext").asBoolean()).isFalse();
        assertThat(statuses(data)).containsExactly("FAILED", "CANCELED", "CONFIRMED", "PAID", "PENDING");
    }

    @Test
    @DisplayName("2. status 하나: status=PAID면 PAID 주문만, totalElements도 거른 개수")
    void singleStatus() throws Exception {
        List<Long> ids = oneOfEachStatus(me);
        Long secondPaid = order(me, OrderStatus.PAID);

        JsonNode data = data(getMyOrders("?status=PAID"));

        assertThat(orderIds(data)).containsExactly(secondPaid, ids.get(1));
        assertThat(statuses(data)).containsOnly("PAID");
        assertThat(data.get("totalElements").asLong()).isEqualTo(2);
    }

    @Test
    @DisplayName("3. status 여러 개: 반복(status=PAID&status=CONFIRMED)과 쉼표(status=PAID,CONFIRMED) 결과가 같다")
    void multipleStatuses() throws Exception {
        List<Long> ids = oneOfEachStatus(me);

        JsonNode repeated = data(getMyOrders("?status=PAID&status=CONFIRMED"));
        JsonNode comma = data(getMyOrders("?status=PAID,CONFIRMED"));

        assertThat(orderIds(repeated)).containsExactly(ids.get(2), ids.get(1));
        assertThat(repeated.get("totalElements").asLong()).isEqualTo(2);
        assertThat(comma).isEqualTo(repeated);
    }

    @Test
    @DisplayName("4. 없는 상태 값(PAIDX)·소문자(paid)는 400 COMMON_001, 빈 값(status=)은 거르지 않음")
    void invalidStatus() throws Exception {
        oneOfEachStatus(me);

        for (String query : new String[] {"?status=PAIDX", "?status=PAID&status=NOPE", "?status=paid"}) {
            getMyOrders(query).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.code").value("COMMON_001"))
                    .andExpect(jsonPath("$.message").value(startsWith("status")));
        }
        assertThat(data(getMyOrders("?status=")).get("totalElements").asLong()).isEqualTo(5);
    }

    @Test
    @DisplayName("5. 거른 뒤 페이지: PAID 3건 · 다른 상태 4건을 size=2로 부르면 PAID 기준 totalElements 3 · totalPages 2")
    void pagingAfterFilter() throws Exception {
        List<Long> ids = oneOfEachStatus(me);
        Long paid2 = order(me, OrderStatus.PAID);
        order(me, OrderStatus.CANCELED);
        Long paid3 = order(me, OrderStatus.PAID);

        JsonNode first = data(getMyOrders("?status=PAID&page=0&size=2"));
        assertThat(orderIds(first)).containsExactly(paid3, paid2);
        assertThat(first.get("totalElements").asLong()).isEqualTo(3);
        assertThat(first.get("totalPages").asInt()).isEqualTo(2);
        assertThat(first.get("hasNext").asBoolean()).isTrue();

        JsonNode second = data(getMyOrders("?status=PAID&page=1&size=2"));
        assertThat(orderIds(second)).containsExactly(ids.get(1));
        assertThat(second.get("hasNext").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("6. 거를 때도 다른 회원의 주문은 나오지 않는다")
    void onlyMineWithFilter() throws Exception {
        Long mine = order(me, OrderStatus.PAID);
        order(other, OrderStatus.PAID);
        order(other, OrderStatus.CONFIRMED);

        JsonNode data = data(getMyOrders("?status=PAID&status=CONFIRMED"));

        assertThat(orderIds(data)).containsExactly(mine);
        assertThat(data.get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("7. size=500으로 불러도 한 페이지 100건까지 (size=100으로 응답), 다음 페이지에 나머지")
    void sizeLimitedTo100() throws Exception {
        manyPaidOrders(105);

        JsonNode first = data(getMyOrders("?size=500"));
        assertThat(first.get("content").size()).isEqualTo(100);
        assertThat(first.get("size").asInt()).isEqualTo(100);
        assertThat(first.get("totalElements").asLong()).isEqualTo(105);
        assertThat(first.get("totalPages").asInt()).isEqualTo(2);
        assertThat(first.get("hasNext").asBoolean()).isTrue();

        JsonNode second = data(getMyOrders("?size=500&page=1"));
        assertThat(second.get("content").size()).isEqualTo(5);
        assertThat(second.get("hasNext").asBoolean()).isFalse();

        assertThat(data(getMyOrders("?size=100")).get("size").asInt()).isEqualTo(100);
        assertThat(data(getMyOrders("")).get("size").asInt()).as("기본값").isEqualTo(10);
    }

    @Test
    @DisplayName("8. N+1 없음: size=500(→100)으로 주문 105건 중 100건을 불러도, status로 걸러도 SQL 3번 (주문 · 개수 · 주문 상품)")
    void noNPlusOne() {
        manyPaidOrders(105);
        order(me, OrderStatus.CANCELED);
        Statistics statistics = statistics();
        statistics.setStatisticsEnabled(true);
        PageRequest size500 = PageRequest.of(0, 500, Sort.by(Sort.Direction.DESC, "id"));

        statistics.clear();
        PageResponse<OrderSummaryResponse> all = orderService.getMyOrders(me.getId(), size500);
        assertThat(all.content()).hasSize(100).allSatisfy(order -> assertThat(order.items()).hasSize(1));
        assertThat(all.size()).isEqualTo(100);
        assertThat(statistics.getEntityFetchCount()).as("LAZY 공동구매·상품을 따로 불러온 횟수").isZero();
        assertThat(statistics.getCollectionFetchCount()).as("주문 상품 목록을 따로 불러온 횟수").isZero();
        assertThat(statistics.getPrepareStatementCount()).as("거르지 않을 때 SQL 수").isEqualTo(3);

        statistics.clear();
        PageResponse<OrderSummaryResponse> paid = orderService.getMyOrders(me.getId(),
                List.of(OrderStatus.PAID, OrderStatus.CONFIRMED), size500);
        assertThat(paid.content()).hasSize(100).allSatisfy(order -> assertThat(order.status()).isEqualTo(OrderStatus.PAID));
        assertThat(paid.totalElements()).isEqualTo(105);
        assertThat(statistics.getEntityFetchCount()).isZero();
        assertThat(statistics.getCollectionFetchCount()).isZero();
        assertThat(statistics.getPrepareStatementCount()).as("거를 때 SQL 수").isEqualTo(3);
    }

    @Test
    @DisplayName("9. 주문 단위로 거른다: PAID 주문 안의 취소된 상품 줄도 items에 그대로 나온다")
    void filterIsByOrder() throws Exception {
        Long orderId = transactionTemplate.execute(s -> {
            Order order = newOrder(me);
            order.addItem(groupBuyRepository.findById(groupBuy.getId()).orElseThrow(), 2, 12_000);
            order.markPaid();
            return orderRepository.save(order).getId();
        });
        Long lastItemId = jdbcTemplate.queryForObject(
                "select max(order_item_id) from order_item where order_id = ?", Long.class, orderId);
        jdbcTemplate.update("update order_item set status = 'CANCELED' where order_item_id = ?", lastItemId);

        JsonNode order = data(getMyOrders("?status=PAID")).get("content").get(0);

        assertThat(order.get("orderId").asLong()).isEqualTo(orderId);
        assertThat(order.get("items").findValuesAsText("status")).containsExactly("ORDERED", "CANCELED");
    }

    /** 상태마다 주문 1건씩 (PENDING, PAID, CONFIRMED, CANCELED, FAILED 순서로 만듦). 반환값은 만든 순서의 orderId */
    private List<Long> oneOfEachStatus(Member member) {
        List<Long> ids = new ArrayList<>();
        for (OrderStatus status : new OrderStatus[] {OrderStatus.PENDING, OrderStatus.PAID, OrderStatus.CONFIRMED,
                OrderStatus.CANCELED, OrderStatus.FAILED}) {
            ids.add(order(member, status));
        }
        return ids;
    }

    /** 공동구매 1개 · 수량 1인 주문을 만들고 주문 상태를 status로 맞춘다. 반환값은 orderId */
    private Long order(Member member, OrderStatus status) {
        Long orderId = transactionTemplate.execute(s -> {
            Order order = newOrder(member);
            return orderRepository.save(order).getId();
        });
        jdbcTemplate.update("update orders set status = ? where order_id = ?", status.name(), orderId);
        return orderId;
    }

    /** 결제 완료(PAID) 주문 count건을 한 트랜잭션에서 만든다 */
    private void manyPaidOrders(int count) {
        transactionTemplate.executeWithoutResult(s -> {
            for (int i = 0; i < count; i++) {
                Order order = newOrder(me);
                order.markPaid();
                orderRepository.save(order);
            }
        });
    }

    private Order newOrder(Member member) {
        Member owner = memberRepository.findById(member.getId()).orElseThrow();
        Order order = Order.create(owner, "MY-ORDER-FILTER-" + ORDER_SEQ.incrementAndGet(),
                "받는분", "010-0000-0000", "서울");
        order.addItem(groupBuyRepository.findById(groupBuy.getId()).orElseThrow(), 1, 12_000);
        return order;
    }

    private ResultActions getMyOrders(String query) throws Exception {
        return mockMvc.perform(get("/api/orders/me" + query).header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken));
    }

    private JsonNode data(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).get("data");
    }

    private static List<Long> orderIds(JsonNode data) {
        List<Long> ids = new ArrayList<>();
        data.get("content").forEach(order -> ids.add(order.get("orderId").asLong()));
        return ids;
    }

    private static List<String> statuses(JsonNode data) {
        List<String> statuses = new ArrayList<>();
        data.get("content").forEach(order -> statuses.add(order.get("status").asText()));
        return statuses;
    }

    private Statistics statistics() {
        return entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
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
