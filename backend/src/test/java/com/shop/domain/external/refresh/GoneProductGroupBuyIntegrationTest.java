package com.shop.domain.external.refresh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.external.client.RequestRateLimiter;
import com.shop.domain.external.client.discogs.DiscogsProductClient;
import com.shop.domain.external.client.discogs.DiscogsProperties;
import com.shop.domain.external.dto.ExternalProductImportRequest;
import com.shop.domain.external.refresh.RefreshRunResult.Status;
import com.shop.domain.external.service.ExternalProductImportService;
import com.shop.domain.groupbuy.dto.GroupBuyCreateRequest;
import com.shop.domain.groupbuy.service.GroupBuyService;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.order.scheduler.OrderScheduler;
import com.shop.domain.order.service.GroupBuyStatusService;
import com.shop.domain.order.service.OrderService;
import com.shop.domain.payment.client.TossPaymentResponse;
import com.shop.domain.payment.client.TossPaymentsClient;
import com.shop.domain.payment.client.TossPaymentsException;
import com.shop.domain.payment.service.PaymentCleanupService;
import com.shop.domain.payment.service.PaymentService;
import com.shop.domain.product.entity.ItemCondition;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.RestClient;

/**
 * 외부에서 없어진 상품(404 2번 연속)의 공동구매 처리 (팀장님 조건):
 * GONE·판매 중단과 같은 트랜잭션에서 OPEN 공동구매만 FAILED, 그 자리에서는 토스를 부르지 않고
 * 기존 실패 환불 스케줄러(OrderScheduler, 재시도 포함)가 환불한다.
 * Discogs는 MockRestServiceServer, 토스는 Mockito로 대신한다 (실제 호출 없음).
 * OrderScheduler는 test 프로필에서 빈이 아니라 직접 만들어 같은 메서드를 부른다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.external-product-refresh.enabled=true")
class GoneProductGroupBuyIntegrationTest {

    private static final String BASE_URL = "https://api.discogs.test";
    private static final Pattern RELEASE = Pattern.compile("/releases/(\\d+)$");
    private static final String PASSWORD = "password123";
    private static final AtomicInteger NEXT_BASE = new AtomicInteger(70_000);
    private static final int ITEM_PRICE = 45_000;
    private static final int SHIPPING = 12_000;
    private static MockRestServiceServer server;

    @TestBean(name = "discogsProductClient")
    DiscogsProductClient discogsProductClient;

    static DiscogsProductClient discogsProductClient() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        DiscogsProperties properties = new DiscogsProperties("dummy-test-token", BASE_URL, "Team4GroupBuy/1.0",
                Duration.ofSeconds(3), Duration.ofSeconds(5), 20, 1000);
        return new DiscogsProductClient(builder, properties,
                new RequestRateLimiter(1000, Duration.ofMinutes(1), Clock.systemUTC()));
    }

    @MockitoBean
    TossPaymentsClient tossPaymentsClient;

    @MockitoSpyBean
    GroupBuyService groupBuyService;

    @Autowired ExternalProductRefreshService refreshService;
    @Autowired ExternalProductImportService importService;
    @Autowired GroupBuyStatusService groupBuyStatusService;
    @Autowired PaymentService paymentService;
    @Autowired OrderService orderService;
    @Autowired PaymentCleanupService paymentCleanupService;
    @Autowired CategoryRepository categoryRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired Clock clock;

    /** 404를 돌려줄 외부 ID */
    final Set<Integer> gone = ConcurrentHashMap.newKeySet();
    int base;
    Long categoryId;

    @BeforeEach
    void setUp() {
        cleanUp();
        base = NEXT_BASE.getAndAdd(100);
        server.reset();
        server.expect(manyTimes(), requestTo(Matchers.matchesPattern(".*/releases/\\d+")))
                .andRespond(request -> {
                    Matcher m = RELEASE.matcher(request.getURI().getPath());
                    m.find();
                    int id = Integer.parseInt(m.group(1));
                    if (gone.contains(id)) {
                        return withStatus(HttpStatus.NOT_FOUND).createResponse(request);
                    }
                    return withSuccess(body(id), MediaType.APPLICATION_JSON).createResponse(request);
                });
        categoryId = categoryRepository.save(Category.create("음반")).getId();
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong(), anyString()))
                .willAnswer(i -> done(i.getArgument(0), i.getArgument(1), i.<Long>getArgument(2)));
        given(tossPaymentsClient.cancel(anyString(), anyString(), any(), anyString()))
                .willAnswer(i -> canceled(i.getArgument(0)));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("404 2번 연속: GONE·판매 중단과 함께 OPEN 공동구매 FAILED. 그때 토스는 안 부르고, 실패 환불 스케줄러가 환불한다")
    void goneFailsOpenGroupBuyAndSchedulerRefunds() throws Exception {
        long productId = importProduct(1);
        long groupBuyId = openGroupBuy(productId);
        String buyer = buyer("buyer1");
        JsonNode order = orderAndPay(buyer, groupBuyId, 2); // 45,000 x 2 + 12,000 = 102,000
        markGone(1);
        makeDue(productId);

        refreshService.runOnce(); // 404 1번: 아무것도 안 함
        assertThat(groupBuyStatus(groupBuyId)).isEqualTo("OPEN");
        assertThat(product(productId).get("is_discontinued")).isEqualTo(false);

        RefreshRunResult result = refreshService.runOnce(); // 404 2번 연속

        assertThat(result.gone()).isEqualTo(1);
        assertThat(syncRow(productId).get("status")).isEqualTo("GONE");
        assertThat(product(productId).get("is_discontinued")).isEqualTo(true);
        assertThat(groupBuyStatus(groupBuyId)).isEqualTo("FAILED");
        assertThat(jdbcTemplate.queryForObject("select final_shipping_fee from group_buy where group_buy_id = ?",
                Integer.class, groupBuyId)).isNull();
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString()); // 갱신은 토스를 안 부름
        assertThat(orderStatus(order)).isEqualTo("PAID");

        List<Long> targets = paymentService.findRefundTargetIds();
        assertThat(targets).hasSize(1);
        orderScheduler().closeGroupBuysAndRefund(); // 기존 실패 환불 스케줄러 (1분마다)

        verify(tossPaymentsClient, times(1)).cancel(eq("pk-" + orderNumber(order)), anyString(), eq(102_000L),
                eq("refund-item-" + targets.get(0)));
        assertThat(orderStatus(order)).isEqualTo("CANCELED");
        assertThat(paymentService.findRefundTargetIds()).isEmpty();
    }

    @Test
    @DisplayName("환불이 실패하면 스케줄러가 재시도 간격(10분)이 지난 뒤 다시 환불한다")
    void schedulerRetriesRefund() throws Exception {
        long productId = importProduct(1);
        long groupBuyId = openGroupBuy(productId);
        JsonNode order = orderAndPay(buyer("buyer1"), groupBuyId, 1);
        goneNow(productId, 1);
        willThrow(new TossPaymentsException(500, "PROVIDER_ERROR", "일시적인 오류", true))
                .given(tossPaymentsClient).cancel(anyString(), anyString(), any(), anyString());

        orderScheduler().closeGroupBuysAndRefund();
        assertThat(orderStatus(order)).isEqualTo("PAID");

        willAnswer(i -> canceled(i.getArgument(0)))
                .given(tossPaymentsClient).cancel(anyString(), anyString(), any(), anyString());
        orderScheduler().closeGroupBuysAndRefund(); // 아직 10분 전: 다시 시도하지 않음
        assertThat(orderStatus(order)).isEqualTo("PAID");

        // 10분이 지난 것처럼 마지막 실패 기록 시각을 11분 앞으로 옮긴다 (실패 기록 시각은 JPA Auditing이 서버 시각으로 남긴다)
        jdbcTemplate.update("update payment_log set created_at = ? where event = 'FAIL'",
                LocalDateTime.now(clock).minusMinutes(11));
        orderScheduler().closeGroupBuysAndRefund();

        assertThat(orderStatus(order)).isEqualTo("CANCELED");
        verify(tossPaymentsClient, times(2)).cancel(anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("참여자가 없으면 환불 없이 FAILED로 닫힌다 (토스 호출 없음)")
    void goneWithoutParticipants() {
        long productId = importProduct(1);
        long groupBuyId = openGroupBuy(productId);

        goneNow(productId, 1);
        orderScheduler().closeGroupBuysAndRefund();

        assertThat(groupBuyStatus(groupBuyId)).isEqualTo("FAILED");
        assertThat(paymentService.findRefundTargetIds()).isEmpty();
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("SUCCESS·배송 중 공동구매는 그대로 둔다 (판매 중단만)")
    void successAndShippingUntouched() {
        long productId = importProduct(1);
        long groupBuyId = openGroupBuy(productId);
        jdbcTemplate.update("update group_buy set status = 'SUCCESS', final_shipping_fee = ?, "
                + "shipping_status = 'SHIPPING' where group_buy_id = ?", SHIPPING, groupBuyId);

        goneNow(productId, 1);

        assertThat(product(productId).get("is_discontinued")).isEqualTo(true);
        assertThat(groupBuyStatus(groupBuyId)).isEqualTo("SUCCESS");
        assertThat(jdbcTemplate.queryForObject("select shipping_status from group_buy where group_buy_id = ?",
                String.class, groupBuyId)).isEqualTo("SHIPPING");
    }

    @Test
    @DisplayName("FAILED가 된 뒤 결제 대기 주문을 승인하면 거절되고 토스 승인은 부르지 않는다")
    void pendingOrderCannotBePaidAfterFailed() throws Exception {
        long productId = importProduct(1);
        long groupBuyId = openGroupBuy(productId);
        String buyer = buyer("buyer1");
        JsonNode order = createOrder(buyer, groupBuyId, 1);

        goneNow(productId, 1);

        confirm(buyer, order).andExpect(status().is4xxClientError());
        verify(tossPaymentsClient, never()).confirm(anyString(), anyString(), anyLong(), anyString());
        assertThat(jdbcTemplate.queryForObject("select current_count from group_buy where group_buy_id = ?",
                Integer.class, groupBuyId)).isZero();
    }

    @Test
    @DisplayName("같은 트랜잭션: 공동구매 FAILED 처리가 실패하면 GONE·판매 중단·404 횟수도 되돌리고 다음 실행에 다시 한다")
    void sameTransaction() {
        long productId = importProduct(1);
        long groupBuyId = openGroupBuy(productId);
        markGone(1);
        makeDue(productId);
        refreshService.runOnce(); // 404 1번
        // 스파이는 트랜잭션 프록시 안쪽(대상 객체)에 걸어야 스텁할 때 진짜 메서드(MANDATORY)를 부르지 않는다
        GroupBuyService target = AopTestUtils.getUltimateTargetObject(groupBuyService);
        willThrow(new IllegalStateException("공동구매 처리 실패 흉내")).given(target).failOpenGroupBuys(anyLong());

        RefreshRunResult failed = refreshService.runOnce();

        assertThat(failed.status()).isEqualTo(Status.FAILED);
        assertThat(syncRow(productId).get("status")).isEqualTo("ACTIVE");
        assertThat(syncRow(productId).get("not_found_count")).isEqualTo(1);
        assertThat(product(productId).get("is_discontinued")).isEqualTo(false);
        assertThat(groupBuyStatus(groupBuyId)).isEqualTo("OPEN");

        org.mockito.Mockito.reset(target);
        refreshService.runOnce();

        assertThat(syncRow(productId).get("status")).isEqualTo("GONE");
        assertThat(product(productId).get("is_discontinued")).isEqualTo(true);
        assertThat(groupBuyStatus(groupBuyId)).isEqualTo("FAILED");
    }

    // ---- helpers ----

    private OrderScheduler orderScheduler() {
        return new OrderScheduler(groupBuyStatusService, paymentService, orderService, paymentCleanupService, clock);
    }

    private void markGone(int offset) {
        gone.add(base + offset);
    }

    /** 404 2번 연속으로 판매 중단까지 */
    private void goneNow(long productId, int offset) {
        markGone(offset);
        makeDue(productId);
        refreshService.runOnce();
        refreshService.runOnce();
        assertThat(syncRow(productId).get("status")).isEqualTo("GONE");
    }

    private long importProduct(int offset) {
        return importService.importProduct(String.valueOf(base + offset),
                new ExternalProductImportRequest(categoryId, ItemCondition.NEW, null)).productId();
    }

    private long openGroupBuy(long productId) {
        LocalDateTime now = LocalDateTime.now(clock);
        return groupBuyService.createGroupBuy(new GroupBuyCreateRequest(productId, "일본", ITEM_PRICE, 120_000,
                25_000, SHIPPING, SHIPPING, SHIPPING, 10, 30, 3, now.minusMinutes(1), now.plusDays(14)));
    }

    private void makeDue(long productId) {
        jdbcTemplate.update("update external_product_sync set last_checked_at = ? where product_id = ?",
                LocalDateTime.now(clock).minusHours(6), productId);
    }

    private String buyer(String nickname) throws Exception {
        String email = nickname + "@test.com";
        memberRepository.save(Member.createUser(email, passwordEncoder.encode(PASSWORD), "홍길동", nickname,
                "010-1234-5678"));
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return "Bearer " + objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    private JsonNode createOrder(String token, long groupBuyId, int quantity) throws Exception {
        String body = mockMvc.perform(post("/api/orders").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "items", List.of(Map.of("groupBuyId", groupBuyId, "quantity", quantity)),
                                "receiverName", "홍길동", "receiverPhone", "010-1234-5678",
                                "address", "서울특별시 중구 세종대로 110"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).get("data");
    }

    private ResultActions confirm(String token, JsonNode order) throws Exception {
        return mockMvc.perform(post("/api/payments/confirm").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("paymentKey", "pk-" + orderNumber(order),
                        "orderId", orderNumber(order), "amount", order.get("totalPrice").asInt()))));
    }

    private JsonNode orderAndPay(String token, long groupBuyId, int quantity) throws Exception {
        JsonNode order = createOrder(token, groupBuyId, quantity);
        confirm(token, order).andExpect(status().isOk());
        return order;
    }

    private static String orderNumber(JsonNode order) {
        return order.get("orderNumber").asText();
    }

    private String orderStatus(JsonNode order) {
        return jdbcTemplate.queryForObject("select status from orders where order_number = ?", String.class,
                orderNumber(order));
    }

    private String groupBuyStatus(long groupBuyId) {
        return jdbcTemplate.queryForObject("select status from group_buy where group_buy_id = ?", String.class,
                groupBuyId);
    }

    private Map<String, Object> syncRow(long productId) {
        return jdbcTemplate.queryForMap("select * from external_product_sync where product_id = ?", productId);
    }

    private Map<String, Object> product(long productId) {
        return jdbcTemplate.queryForMap("select * from product where product_id = ?", productId);
    }

    private static TossPaymentResponse done(String paymentKey, String orderId, long amount) {
        OffsetDateTime now = OffsetDateTime.now();
        return new TossPaymentResponse(paymentKey, orderId, "음반", "DONE", "카드", amount, amount, now, now);
    }

    private static TossPaymentResponse canceled(String paymentKey) {
        OffsetDateTime now = OffsetDateTime.now();
        return new TossPaymentResponse(paymentKey, null, "음반", "CANCELED", "카드", null, 0L, now, now);
    }

    private static String body(int id) {
        return """
                {"id":%d,"title":"Album %d","country":"Japan","year":1997,
                 "artists":[{"name":"Artist %d","join":""}],
                 "formats":[{"name":"Vinyl","qty":"1","descriptions":["LP"]}],
                 "images":[{"type":"primary","uri":"https://i.discogs.com/%d.jpg"}],
                 "labels":[{"name":"Label"}],
                 "uri":"https://www.discogs.com/release/%d"}
                """.formatted(id, id, id, id, id);
    }

    private void cleanUp() {
        jdbcTemplate.update("delete from external_product_sync");
        jdbcTemplate.update("delete from external_auto_import");
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from payment_log");
        jdbcTemplate.update("delete from payment");
        jdbcTemplate.update("delete from order_item");
        jdbcTemplate.update("delete from orders");
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from product_image");
        jdbcTemplate.update("delete from group_buy");
        jdbcTemplate.update("delete from product");
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
