package com.shop.domain.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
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
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.order.service.OrderService;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.global.response.PageResponse;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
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
 * 내 주문 목록 GET /api/orders/me 의 items(주문 상품 목록)와 주문 상품 응답의 새 필드
 * (participantCount · targetCount · endAt · soloShippingFee · savingAmount) 통합 테스트.
 * 주문은 토스 결제를 거치지 않고 Order 엔티티의 공개 메서드로 만든다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MyOrderItemsIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final AtomicInteger ORDER_SEQ = new AtomicInteger();
    /** 혼자 배송비 38,000 / 구간 12,000 · 12,000 · 9,000, 목표 10명 */
    private static final int SOLO = 38_000;
    private static final ShippingFeeTiers TIERS = new ShippingFeeTiers(12_000, 12_000, 9_000);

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
    Category category;
    LocalDateTime endAt;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        me = memberRepository.save(Member.createUser("me@test.com", passwordEncoder.encode(PASSWORD),
                "나", "내닉네임", "010-1111-1111"));
        other = memberRepository.save(Member.createUser("other@test.com", passwordEncoder.encode(PASSWORD),
                "다른사람", "다른닉", "010-2222-2222"));
        myToken = login("me@test.com");
        category = categoryRepository.save(Category.create("피규어"));
        endAt = LocalDateTime.now().plusDays(10).truncatedTo(ChronoUnit.SECONDS);
    }

    @AfterEach
    void tearDown() {
        statistics().setStatisticsEnabled(false);
        cleanUp();
    }

    @Test
    @DisplayName("1. 주문마다 items가 있고, 장바구니 주문(상품 2개)이면 2줄이 orderItemId 오름차순")
    void itemsPerOrder() throws Exception {
        GroupBuy first = groupBuy("건담", "/uploads/gundam.jpg", 5);
        GroupBuy second = groupBuy("자쿠", "/uploads/zaku.jpg", 5);
        Long single = paidOrder(me, List.of(first), 1);
        Long cart = paidOrder(me, List.of(first, second), 2);

        String body = getMyOrders("").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode content = objectMapper.readTree(body).at("/data/content");

        assertThat(content).hasSize(2);
        JsonNode cartOrder = content.get(0);
        assertThat(cartOrder.get("orderId").asLong()).isEqualTo(cart);
        assertThat(cartOrder.get("items")).hasSize(2);
        assertThat(cartOrder.at("/items/0/productName").asText()).isEqualTo("건담");
        assertThat(cartOrder.at("/items/1/productName").asText()).isEqualTo("자쿠");
        assertThat(cartOrder.at("/items/0/orderItemId").asLong())
                .isLessThan(cartOrder.at("/items/1/orderItemId").asLong());
        assertThat(content.get(1).get("orderId").asLong()).isEqualTo(single);
        assertThat(content.get(1).get("items")).hasSize(1);
    }

    @Test
    @DisplayName("2. 새 필드: participantCount · targetCount · endAt · soloShippingFee가 공동구매 값과 같고, savingAmount는 모집 중 예상값")
    void newFields() throws Exception {
        GroupBuy groupBuy = groupBuy("건담", null, 7);
        paidOrder(me, List.of(groupBuy), 1);

        JsonNode item = firstItem(getMyOrders(""));

        assertThat(item.get("participantCount").asInt()).isEqualTo(7);
        assertThat(item.get("targetCount").asInt()).isEqualTo(10);
        assertThat(LocalDateTime.parse(item.get("endAt").asText())).isEqualTo(endAt);
        assertThat(item.get("soloShippingFee").asInt()).isEqualTo(SOLO);
        // 모집 중: 낸 배송비 12,000 기준 예상값 38,000 - 12,000
        assertThat(item.get("savingAmount").asInt()).isEqualTo(26_000);
    }

    @Test
    @DisplayName("3. 기존 필드는 그대로 (주문 요약·주문 상품 응답)")
    void existingFieldsUnchanged() throws Exception {
        GroupBuy groupBuy = groupBuy("건담", "/uploads/gundam.jpg", 5);
        Long orderId = paidOrder(me, List.of(groupBuy), 2);

        String body = getMyOrders("").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode order = objectMapper.readTree(body).at("/data/content/0");

        assertThat(order.get("orderId").asLong()).isEqualTo(orderId);
        assertThat(order.get("orderNumber").asText()).startsWith("MY-ORDER-TEST-");
        assertThat(order.get("orderName").asText()).isEqualTo("건담");
        assertThat(order.get("status").asText()).isEqualTo("PAID");
        assertThat(order.get("totalPrice").asInt()).isEqualTo(45_000 * 2 + 12_000);
        assertThat(order.get("itemCount").asInt()).isEqualTo(1);
        assertThat(order.get("thumbnailUrl").asText()).isEqualTo("/uploads/gundam.jpg");
        assertThat(order.get("orderedAt").asText()).isNotBlank();
        assertThat(order.get("confirmedAt").isNull()).isTrue();

        JsonNode item = order.at("/items/0");
        assertThat(item.get("groupBuyId").asLong()).isEqualTo(groupBuy.getId());
        assertThat(item.get("productId").asLong()).isEqualTo(groupBuy.getProduct().getId());
        assertThat(item.get("thumbnailUrl").asText()).isEqualTo("/uploads/gundam.jpg");
        assertThat(item.get("quantity").asInt()).isEqualTo(2);
        assertThat(item.get("itemPrice").asInt()).isEqualTo(45_000);
        assertThat(item.get("shippingFee").asInt()).isEqualTo(12_000);
        assertThat(item.get("amount").asInt()).isEqualTo(45_000 * 2 + 12_000);
        assertThat(item.get("shippingRefundAmount").asInt()).isZero();
        assertThat(item.get("status").asText()).isEqualTo("ORDERED");
        assertThat(item.get("groupBuyStatus").asText()).isEqualTo("OPEN");
        assertThat(item.get("shippingStatus").asText()).isEqualTo("NONE");
        assertThat(item.get("deliveredAt").isNull()).isTrue();
    }

    @Test
    @DisplayName("4. 주문 상세 GET /api/orders/{id} 의 items에도 새 필드가 나온다")
    void detailHasNewFields() throws Exception {
        Long orderId = paidOrder(me, List.of(groupBuy("건담", null, 7)), 1);

        mockMvc.perform(get("/api/orders/" + orderId).header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].participantCount").value(7))
                .andExpect(jsonPath("$.data.items[0].targetCount").value(10))
                .andExpect(jsonPath("$.data.items[0].endAt").isNotEmpty())
                .andExpect(jsonPath("$.data.items[0].soloShippingFee").value(SOLO))
                .andExpect(jsonPath("$.data.items[0].savingAmount").value(26_000));
    }

    @Test
    @DisplayName("5. 다른 회원의 주문·주문 상품은 나오지 않는다")
    void onlyMine() throws Exception {
        GroupBuy groupBuy = groupBuy("건담", null, 5);
        paidOrder(other, List.of(groupBuy), 1);
        Long mine = paidOrder(me, List.of(groupBuy), 1);

        getMyOrders("").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].orderId").value(mine))
                .andExpect(jsonPath("$.data.content[0].items.length()").value(1));
    }

    @Test
    @DisplayName("6. 취소된 주문 상품은 status=CANCELED로 남고 savingAmount는 null")
    void canceledItem() throws Exception {
        GroupBuy kept = groupBuy("건담", null, 5);
        GroupBuy failed = groupBuy("자쿠", null, 5);
        Long orderId = paidOrder(me, List.of(kept, failed), 1);
        transactionTemplate.executeWithoutResult(s -> {
            Order order = orderRepository.findById(orderId).orElseThrow();
            order.cancelItem(order.getOrderItems().stream()
                    .filter(i -> i.getGroupBuy().getId().equals(failed.getId())).findFirst().orElseThrow());
        });

        getMyOrders("").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].items.length()").value(2))
                .andExpect(jsonPath("$.data.content[0].items[0].status").value("ORDERED"))
                .andExpect(jsonPath("$.data.content[0].items[0].savingAmount").value(26_000))
                .andExpect(jsonPath("$.data.content[0].items[1].status").value("CANCELED"))
                .andExpect(jsonPath("$.data.content[0].items[1].savingAmount").value(nullValue()));
    }

    @Test
    @DisplayName("7. N+1 없음: 주문 3건 · 상품 5줄 (공동구매·상품 모두 다름)을 2건씩 조회해도 SQL 3번 (주문 · 개수 · 주문 상품)")
    void noNPlusOne() {
        for (int i = 1; i <= 3; i++) {
            GroupBuy a = groupBuy("상품" + i + "A", "/uploads/" + i + "a.jpg", 5);
            if (i == 1) {
                paidOrder(me, List.of(a), 1);
            } else {
                paidOrder(me, List.of(a, groupBuy("상품" + i + "B", "/uploads/" + i + "b.jpg", 5)), 1);
            }
        }
        Statistics statistics = statistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        PageResponse<OrderSummaryResponse> page = orderService.getMyOrders(me.getId(),
                PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "id")));

        assertThat(page.content()).hasSize(2);
        assertThat(page.content()).allSatisfy(order -> assertThat(order.items()).hasSize(2));
        assertThat(page.content().get(0).items().get(0).savingAmount()).isEqualTo(26_000);
        assertThat(page.totalElements()).isEqualTo(3);
        assertThat(statistics.getEntityFetchCount()).as("LAZY 공동구매·상품을 따로 불러온 횟수").isZero();
        assertThat(statistics.getCollectionFetchCount()).as("주문 상품 목록을 따로 불러온 횟수").isZero();
        assertThat(statistics.getPrepareStatementCount()).as("실행한 SQL 수").isEqualTo(3);
    }

    @Test
    @DisplayName("8. 페이지는 주문 기준: 주문 3건을 size=2로 부르면 주문 2건 · hasNext=true, 상품 줄은 그 주문의 것 전부")
    void pagingByOrder() throws Exception {
        GroupBuy a = groupBuy("A", null, 5);
        GroupBuy b = groupBuy("B", null, 5);
        GroupBuy c = groupBuy("C", null, 5);
        Long oldest = paidOrder(me, List.of(a), 1);
        paidOrder(me, List.of(a, b, c), 1);
        paidOrder(me, List.of(b, c), 1);

        getMyOrders("?page=0&size=2").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.content[0].items.length()").value(2))
                .andExpect(jsonPath("$.data.content[1].items.length()").value(3))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.hasNext").value(true));

        getMyOrders("?page=1&size=2").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].orderId").value(oldest))
                .andExpect(jsonPath("$.data.content[0].items.length()").value(1))
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @Test
    @DisplayName("9. savingAmount: 목표 달성 마감으로 확정 배송비가 내려가면 차액 환불 전에도 확정 기준 (38,000 - 9,000)")
    void savingAmountUsesFinalFee() throws Exception {
        GroupBuy groupBuy = groupBuy("건담", null, 5);
        paidOrder(me, List.of(groupBuy), 1);
        jdbcTemplate.update("update group_buy set status = 'SUCCESS', participant_count = 25, final_shipping_fee = 9000"
                + " where group_buy_id = ?", groupBuy.getId());

        JsonNode item = firstItem(getMyOrders(""));

        assertThat(item.get("shippingFee").asInt()).isEqualTo(12_000);
        assertThat(item.get("shippingRefundAmount").asInt()).isZero();
        assertThat(item.get("savingAmount").asInt()).isEqualTo(29_000);
    }

    private JsonNode firstItem(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/content/0/items/0");
    }

    private ResultActions getMyOrders(String query) throws Exception {
        return mockMvc.perform(get("/api/orders/me" + query).header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken));
    }

    /** 상품 1개와 그 상품의 모집 중 공동구매 (가격 45,000, 목표 10명, 한정 90개, 지금 참여 participants명) */
    private GroupBuy groupBuy(String productName, String thumbnailUrl, int participants) {
        Product product = productRepository.save(
                Product.create(category, productName, "설명", thumbnailUrl, ItemCondition.NEW));
        GroupBuy groupBuy = groupBuyRepository.save(GroupBuy.create(product, "일본", 45_000, 180_000, SOLO, TIERS,
                10, 90, 9, LocalDateTime.now().minusDays(1), endAt));
        jdbcTemplate.update("update group_buy set participant_count = ? where group_buy_id = ?",
                participants, groupBuy.getId());
        return groupBuy;
    }

    /** 결제 완료(PAID) 주문 (공동구매마다 quantity개, 1인 배송비 12,000). 반환값은 orderId */
    private Long paidOrder(Member member, List<GroupBuy> groupBuys, int quantity) {
        return transactionTemplate.execute(s -> {
            Member owner = memberRepository.findById(member.getId()).orElseThrow();
            Order order = Order.create(owner, "MY-ORDER-TEST-" + ORDER_SEQ.incrementAndGet(),
                    "받는분", "010-0000-0000", "서울");
            for (GroupBuy groupBuy : groupBuys) {
                order.addItem(groupBuyRepository.findById(groupBuy.getId()).orElseThrow(), quantity, 12_000);
            }
            order.markPaid();
            return orderRepository.save(order).getId();
        });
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
