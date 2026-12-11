package com.shop.global.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * API별 권한 점검 (설계서 7장).
 * - 상품·카테고리·공동구매 조회, 상품 리뷰 목록: 누구나 → 비로그인 200
 * - 장바구니·주문·결제·내 정보·로그아웃: 로그인 → 비로그인 401 AUTH_005
 * - 리뷰 작성·수정·삭제: USER → 비로그인 401 AUTH_005, ADMIN 403 AUTH_004
 * - /api/admin/**: ADMIN → USER 403 AUTH_004
 * 새 컨트롤러 API가 생기면 아래 목록에 한 줄 추가한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class SecurityAccessTest {

    private static final String PASSWORD = "password123";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    GroupBuyRepository groupBuyRepository;

    @Autowired
    Clock clock;

    Long productId;
    Long groupBuyId;

    @BeforeEach
    void setUp() {
        cleanUp();
        Category category = categoryRepository.save(Category.create("권한테스트"));
        Product product = productRepository.save(Product.create(category, "권한 상품", "설명", null, ItemCondition.NEW));
        LocalDateTime now = LocalDateTime.now(clock);
        GroupBuy groupBuy = groupBuyRepository.save(GroupBuy.create(product, "일본", 10_000, 9_000, 12_000,
                ShippingFeeTiers.flat(4500),
                2, 10, 5, now.minusDays(1), now.plusDays(1)));
        productId = product.getId();
        groupBuyId = groupBuy.getId();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    /** 누구나 호출 가능한 조회 API (Method, URL 템플릿). {p}=상품 ID, {g}=공동구매 ID */
    static Stream<Arguments> publicApis() {
        return Stream.of(
                Arguments.of("GET", "/api/categories"),
                Arguments.of("GET", "/api/products"),
                Arguments.of("GET", "/api/products/{p}"),
                Arguments.of("GET", "/api/products/{p}/reviews"),
                Arguments.of("GET", "/api/group-buys"),
                Arguments.of("GET", "/api/group-buys/{g}"));
    }

    /** 로그인이 필요한 API 전체 (USER 전용 리뷰 API 포함) */
    static Stream<Arguments> loginApis() {
        return Stream.concat(memberOrAdminApis(), reviewApis());
    }

    /** 리뷰 작성·수정·삭제: USER만 (설계서 7장). 수정·삭제의 작성자 확인은 리뷰 서비스 */
    static Stream<Arguments> reviewApis() {
        return Stream.of(
                Arguments.of("POST", "/api/reviews"),
                Arguments.of("PATCH", "/api/reviews/1"),
                Arguments.of("DELETE", "/api/reviews/1"));
    }

    /** 로그인만 되면 USER·ADMIN 모두 호출 가능한 API */
    static Stream<Arguments> memberOrAdminApis() {
        return Stream.of(
                Arguments.of("POST", "/api/auth/logout"),
                Arguments.of("GET", "/api/members/me"),
                Arguments.of("PATCH", "/api/members/me"),
                Arguments.of("PATCH", "/api/members/me/password"),
                Arguments.of("DELETE", "/api/members/me"),
                Arguments.of("POST", "/api/cart-items"),
                Arguments.of("GET", "/api/cart-items"),
                Arguments.of("PATCH", "/api/cart-items/1"),
                Arguments.of("DELETE", "/api/cart-items/1"),
                Arguments.of("POST", "/api/orders"),
                Arguments.of("GET", "/api/orders/me"),
                Arguments.of("GET", "/api/orders/1"),
                Arguments.of("POST", "/api/orders/1/cancel"),
                Arguments.of("POST", "/api/orders/1/confirm"),
                Arguments.of("POST", "/api/payments/confirm"));
    }

    /** 관리자 API */
    static Stream<Arguments> adminApis() {
        return Stream.of(
                Arguments.of("GET", "/api/admin/members"),
                Arguments.of("POST", "/api/admin/group-buys"),
                Arguments.of("PATCH", "/api/admin/group-buys/1/shipping-status"),
                Arguments.of("POST", "/api/admin/products/{p}/images"));
    }

    @ParameterizedTest(name = "{0} {1} → 200")
    @MethodSource("publicApis")
    @DisplayName("공개 조회 API는 토큰 없이 200")
    void publicApiWithoutToken(String method, String url) throws Exception {
        mockMvc.perform(build(method, url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @ParameterizedTest(name = "{0} {1} → 401 AUTH_005")
    @MethodSource("loginApis")
    @DisplayName("로그인 API는 토큰 없이 401 AUTH_005")
    void loginApiWithoutToken(String method, String url) throws Exception {
        mockMvc.perform(build(method, url))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
    }

    @ParameterizedTest(name = "{0} {1} → 401 AUTH_005")
    @MethodSource("adminApis")
    @DisplayName("관리자 API는 토큰 없이 401 AUTH_005")
    void adminApiWithoutToken(String method, String url) throws Exception {
        mockMvc.perform(build(method, url))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
    }

    @ParameterizedTest(name = "{0} {1} → 403 AUTH_004")
    @MethodSource("adminApis")
    @DisplayName("관리자 API는 USER 토큰으로 403 AUTH_004")
    void adminApiWithUserToken(String method, String url) throws Exception {
        String userToken = login(saveUser("access-user@test.com", "권한유저"));

        mockMvc.perform(build(method, url).header(HttpHeaders.AUTHORIZATION, userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
    }

    @ParameterizedTest(name = "{0} {1} → 401/403 아님")
    @MethodSource("memberOrAdminApis")
    @DisplayName("리뷰를 뺀 로그인 API는 ADMIN 토큰으로도 권한 오류가 나지 않는다")
    void loginApiWithAdminToken(String method, String url) throws Exception {
        String adminToken = adminToken();

        int status = mockMvc.perform(build(method, url).header(HttpHeaders.AUTHORIZATION, adminToken))
                .andReturn().getResponse().getStatus();
        // 401·403이 아니면 보안 필터는 통과한 것 (400 입력값 오류·404 없음 등은 서비스 단계의 결과)
        assertThat(status).isNotIn(401, 403);
    }

    @ParameterizedTest(name = "{0} {1} → 403 AUTH_004")
    @MethodSource("reviewApis")
    @DisplayName("리뷰 작성·수정·삭제는 ADMIN 토큰으로 403 AUTH_004 (USER 전용)")
    void reviewApiWithAdminToken(String method, String url) throws Exception {
        mockMvc.perform(build(method, url).header(HttpHeaders.AUTHORIZATION, adminToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
    }

    @ParameterizedTest(name = "{0} {1} → 401/403 아님")
    @MethodSource("reviewApis")
    @DisplayName("리뷰 작성·수정·삭제는 USER 토큰이면 보안 필터를 통과한다")
    void reviewApiWithUserToken(String method, String url) throws Exception {
        String userToken = login(saveUser("review-user@test.com", "리뷰유저"));

        int status = mockMvc.perform(build(method, url).header(HttpHeaders.AUTHORIZATION, userToken))
                .andReturn().getResponse().getStatus();
        assertThat(status).isNotIn(401, 403);
    }

    private String adminToken() throws Exception {
        memberRepository.save(Member.createAdmin("access-admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        return login("access-admin@test.com");
    }

    private MockHttpServletRequestBuilder build(String method, String url) {
        String resolved = url.replace("{p}", String.valueOf(productId)).replace("{g}", String.valueOf(groupBuyId));
        MockHttpServletRequestBuilder builder = request(HttpMethod.valueOf(method), resolved);
        if (!"GET".equals(method)) {
            builder.contentType(MediaType.APPLICATION_JSON).content("{}");
        }
        return builder;
    }

    private String saveUser(String email, String nickname) {
        memberRepository.save(Member.createUser(email, passwordEncoder.encode(PASSWORD), "권한", nickname,
                "010-0000-0000"));
        return email;
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return "Bearer " + objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    /** FK 순서대로 지운다 (다른 통합 테스트와 같은 H2 DB를 쓴다) */
    private void cleanUp() {
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from payment_log");
        jdbcTemplate.update("delete from payment");
        jdbcTemplate.update("delete from order_item");
        jdbcTemplate.update("delete from orders");
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from product_image");
        groupBuyRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
