package com.shop.domain.order.customs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.payment.repository.PaymentLogRepository;
import com.shop.domain.payment.repository.PaymentRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.global.customs.CustomsCodeDecryptor;
import com.shop.global.customs.CustomsCodes;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 주문의 개인통관고유부호: 형식 검증·정규화, 선택값, DB 암호문 저장, 응답 마스킹, 로그에 원문 없음. (가짜 값만 사용)
 * 기본 설정(app.order.customs-code-required=false). 필수 설정은 CustomsCodeRequiredIntegrationTest.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class CustomsCodeOrderIntegrationTest {

    static final String CODE = "P123456789012";
    static final String MASKED = "P********9012";
    private static final String PASSWORD = "password123";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired MemberRepository memberRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired GroupBuyRepository groupBuyRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired OrderItemRepository orderItemRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired PaymentLogRepository paymentLogRepository;
    @Autowired CustomsCodeDecryptor customsCodeDecryptor;
    @Autowired CustomsCodeFormatChecker formatChecker;
    @Autowired Clock clock;

    private String token;
    private GroupBuy groupBuy;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        Category category = categoryRepository.save(Category.create("통관테스트"));
        Product product = productRepository.save(
                Product.create(category, "해외 한정판", "설명", "https://example.com/a.png", ItemCondition.NEW));
        LocalDateTime now = LocalDateTime.now(clock);
        groupBuy = groupBuyRepository.save(GroupBuy.create(product, "미국", 10_000, 9_000, 12_000,
                ShippingFeeTiers.flat(3_000), 3, 10, GroupBuy.maxAllowedPerMember(10, 3),
                now.minusDays(1), now.plusDays(1)));
        memberRepository.save(Member.createUser("customs@test.com", passwordEncoder.encode(PASSWORD), "홍길동",
                "통관회원", "010-1234-5678"));
        token = login("customs@test.com");
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    void validCodeIsStoredEncryptedAndReturnedMasked(CapturedOutput output) throws Exception {
        long orderId = createOrder(CODE).andExpect(status().isCreated())
                .andExpect(r -> assertThat(r.getResponse().getContentAsString()).doesNotContain(CODE))
                .andReturn().getResponse().getContentAsString().transform(this::orderId);

        String stored = rawCustomsCode(orderId);
        assertThat(rawMasked(orderId)).isEqualTo(MASKED);
        assertThat(stored).startsWith("v2:").doesNotContain(CODE).doesNotContain("123456789012");
        assertReveals(orderRepository.findById(orderId).orElseThrow());

        MvcResult detail = mockMvc.perform(get("/api/orders/{orderId}", orderId).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maskedCustomsCode").value(MASKED))
                .andReturn();
        assertThat(detail.getResponse().getContentAsString()).doesNotContain(CODE).doesNotContain("\"customsCode\"");
        assertThat(output.getAll()).doesNotContain(CODE);
    }

    @Test
    void lowercaseAndSpacesAreNormalized() throws Exception {
        long orderId = orderId(createOrder("  p123456789012 ").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        assertReveals(orderRepository.findById(orderId).orElseThrow());
    }

    @Test
    void sameCodeIsEncryptedDifferentlyEachTime() throws Exception {
        long first = orderId(createOrder(CODE).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        long second = orderId(createOrder(CODE).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(rawCustomsCode(first)).isNotEqualTo(rawCustomsCode(second));
    }

    @ParameterizedTest
    @ValueSource(strings = {"P12345678901", "P1234567890123", "Q123456789012", "P12345678901A", "P 123456789012",
            "123456789012", "P１２３４５６７８９０１２"})
    void wrongFormatIs400WithoutEchoingValue(String code, CapturedOutput output) throws Exception {
        MvcResult result = createOrder(code)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andReturn();
        String body = result.getResponse().getContentAsString();
        assertThat(body).contains(CustomsCodes.FORMAT_MESSAGE).doesNotContain(code.strip());
        assertThat(output.getAll()).doesNotContain(code.strip());
        assertThat(orderRepository.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void blankMeansNotProvided(String code) throws Exception {
        long orderId = orderId(createOrder(code).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(rawCustomsCode(orderId)).isNull();
        assertThat(rawMasked(orderId)).isNull();
    }

    @Test
    void missingIsOkWhileOptional() throws Exception {
        long orderId = orderId(createOrder(null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(rawCustomsCode(orderId)).isNull();
        assertThat(rawMasked(orderId)).isNull();
        mockMvc.perform(get("/api/orders/{orderId}", orderId).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maskedCustomsCode").doesNotExist());
    }

    /** v2가 아닌 값이 있으면 시작 검사와 원문 읽기에서 주문 id만 담은 오류가 난다. 조회·목록·취소는 막지 않는다 */
    @Test
    void unsupportedFormatIsReportedWithOrderIdOnly(CapturedOutput output) throws Exception {
        long orderId = orderId(createOrder(CODE).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(formatChecker.check()).isEmpty();
        assertThat(output.getAll()).doesNotContain("지원하지 않는 형식");
        String v1 = "v1:" + "A".repeat(56);
        jdbcTemplate.update("update orders set customs_code = ?, customs_code_masked = null where order_id = ?", v1, orderId);

        assertThat(formatChecker.check()).containsExactly(orderId);
        assertThat(output.getAll()).contains("ERROR").contains("지원하지 않는 형식(v2 아님)")
                .contains("주문 1건, id=[" + orderId + "]").doesNotContain(v1);

        mockMvc.perform(get("/api/orders/{orderId}", orderId).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maskedCustomsCode").value("****"));
        mockMvc.perform(get("/api/orders/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].orderId").value(orderId));
        Order order = orderRepository.findById(orderId).orElseThrow();
        assertThatThrownBy(() -> order.revealCustomsCode(customsCodeDecryptor))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("주문 id=" + orderId).hasMessageContaining("지원하지 않는").hasMessageNotContaining(v1);

        mockMvc.perform(post("/api/orders/{orderId}/cancel", orderId).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maskedCustomsCode").value("****"));
        assertThat(rawCustomsCode(orderId)).isEqualTo(v1);
    }

    // ===== 도우미 =====

    /** 개인키가 있으면 원문이 읽힌다 (공개키만 있는 설정은 하위 테스트에서 바꾼다) */
    void assertReveals(Order order) {
        assertThat(order.revealCustomsCode(customsCodeDecryptor)).isEqualTo(CODE);
    }

    ResultActions createOrder(String customsCode) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of(
                "items", List.of(Map.of("groupBuyId", groupBuy.getId(), "quantity", 1)),
                "receiverName", "홍길동", "receiverPhone", "010-1234-5678", "address", "서울특별시 중구 세종대로 110"));
        if (customsCode != null) {
            body.put("customsCode", customsCode);
        }
        return mockMvc.perform(post("/api/orders").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private long orderId(String responseBody) {
        try {
            return objectMapper.readTree(responseBody).get("data").get("orderId").asLong();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String rawCustomsCode(long orderId) {
        return jdbcTemplate.queryForObject("select customs_code from orders where order_id = ?", String.class, orderId);
    }

    private String rawMasked(long orderId) {
        return jdbcTemplate.queryForObject("select customs_code_masked from orders where order_id = ?", String.class, orderId);
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode data = objectMapper.readTree(body).get("data");
        return "Bearer " + data.get("accessToken").asText();
    }

    private void cleanUp() {
        paymentLogRepository.deleteAllInBatch();
        paymentRepository.deleteAllInBatch();
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
