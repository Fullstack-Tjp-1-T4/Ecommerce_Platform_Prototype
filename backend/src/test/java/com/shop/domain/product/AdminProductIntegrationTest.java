package com.shop.domain.product;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 관리자 상품 등록·수정 API (POST·PATCH /api/admin/products) 통합 테스트 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class AdminProductIntegrationTest {

    private static final String PASSWORD = "password123";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    CategoryRepository categoryRepository;

    Category figure;
    Category shoes;
    String adminToken;
    String userToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        memberRepository.save(Member.createUser("user@test.com", passwordEncoder.encode(PASSWORD),
                "홍길동", "구매자", "010-1234-5678"));
        adminToken = login("admin@test.com");
        userToken = login("user@test.com");
        figure = categoryRepository.save(Category.create("피규어"));
        shoes = categoryRepository.save(Category.create("신발"));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("1. 관리자가 등록하면 201과 productId, 상세에 값이 그대로 · 단종 false · 평점 0.0")
    void create() throws Exception {
        long productId = createProduct(adminToken, validCreateBody())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isNumber())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)
                .transform(this::dataAsLong);

        mockMvc.perform(get("/api/products/{id}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categoryId").value(figure.getId().intValue()))
                .andExpect(jsonPath("$.data.name").value("건담 RX-78 한정판"))
                .andExpect(jsonPath("$.data.description").value("일본 한정 건프라"))
                .andExpect(jsonPath("$.data.thumbnailUrl").value("https://example.com/gundam.jpg"))
                .andExpect(jsonPath("$.data.itemCondition").value("NEW"))
                .andExpect(jsonPath("$.data.discontinued").value(false))
                .andExpect(jsonPath("$.data.avgRating").value(0.0))
                .andExpect(jsonPath("$.data.reviewCount").value(0));
    }

    @Test
    @DisplayName("2. 이름 누락·공백만·101자, 잘못된 itemCondition, 카테고리 누락은 400 COMMON_001")
    void createValidation() throws Exception {
        Map<String, Object> noName = validCreateBody();
        noName.remove("name");
        Map<String, Object> blankName = validCreateBody();
        blankName.put("name", "   ");
        Map<String, Object> longName = validCreateBody();
        longName.put("name", "가".repeat(101));
        Map<String, Object> badCondition = validCreateBody();
        badCondition.put("itemCondition", "BROKEN");
        Map<String, Object> noCategory = validCreateBody();
        noCategory.remove("categoryId");

        for (Map<String, Object> body : new Map[]{noName, blankName, longName, badCondition, noCategory}) {
            createProduct(adminToken, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_001"));
        }
    }

    @Test
    @DisplayName("3. 없는 카테고리로 등록하면 404 CATEGORY_001")
    void createWithUnknownCategory() throws Exception {
        Map<String, Object> body = validCreateBody();
        body.put("categoryId", 999_999L);
        createProduct(adminToken, body)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_001"));
    }

    @Test
    @DisplayName("4. 일반 회원은 등록·수정 모두 403 AUTH_004")
    void userForbidden() throws Exception {
        createProduct(userToken, validCreateBody())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));

        long productId = createdProductId();
        updateProduct(userToken, productId, Map.of("name", "바꾸기"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
    }

    @Test
    @DisplayName("5. name만 보내면 이름만 바뀌고 나머지는 그대로, 응답은 수정된 상세")
    void partialUpdate() throws Exception {
        long productId = createdProductId();

        updateProduct(adminToken, productId, Map.of("name", "건담 재입고"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productId").value(productId))
                .andExpect(jsonPath("$.data.name").value("건담 재입고"))
                .andExpect(jsonPath("$.data.description").value("일본 한정 건프라"))
                .andExpect(jsonPath("$.data.thumbnailUrl").value("https://example.com/gundam.jpg"))
                .andExpect(jsonPath("$.data.itemCondition").value("NEW"))
                .andExpect(jsonPath("$.data.categoryId").value(figure.getId().intValue()))
                .andExpect(jsonPath("$.data.discontinued").value(false));

        // 공백만인 이름으로는 바꿀 수 없다
        updateProduct(adminToken, productId, Map.of("name", "  "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
    }

    @Test
    @DisplayName("6. thumbnailUrl·description에 빈 문자열을 보내면 값이 지워진다 (null)")
    void clearWithEmptyString() throws Exception {
        long productId = createdProductId();

        updateProduct(adminToken, productId, Map.of("thumbnailUrl", "", "description", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.thumbnailUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.description").value(nullValue()))
                .andExpect(jsonPath("$.data.name").value("건담 RX-78 한정판"));
    }

    @Test
    @DisplayName("7. discontinued=true면 단종 필터에 나오고, false로 되돌리면 빠진다")
    void discontinue() throws Exception {
        long productId = createdProductId();

        updateProduct(adminToken, productId, Map.of("discontinued", true, "itemCondition", "USED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.discontinued").value(true))
                .andExpect(jsonPath("$.data.itemCondition").value("USED"));
        mockMvc.perform(get("/api/products").param("discontinued", "true"))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].productId").value(productId));

        updateProduct(adminToken, productId, Map.of("discontinued", false))
                .andExpect(jsonPath("$.data.discontinued").value(false));
        mockMvc.perform(get("/api/products").param("discontinued", "true"))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("8. 카테고리 변경은 반영되고, 없는 카테고리면 404 CATEGORY_001 (값은 그대로)")
    void changeCategory() throws Exception {
        long productId = createdProductId();

        updateProduct(adminToken, productId, Map.of("categoryId", shoes.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categoryId").value(shoes.getId().intValue()))
                .andExpect(jsonPath("$.data.categoryName").value("신발"));

        updateProduct(adminToken, productId, Map.of("categoryId", 999_999L, "name", "바뀌면 안 됨"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_001"));
        mockMvc.perform(get("/api/products/{id}", productId))
                .andExpect(jsonPath("$.data.categoryId").value(shoes.getId().intValue()))
                .andExpect(jsonPath("$.data.name").value("건담 RX-78 한정판"));
    }

    @Test
    @DisplayName("9. 없는 상품을 수정하면 404 PRODUCT_001")
    void updateUnknownProduct() throws Exception {
        updateProduct(adminToken, 999_999L, Map.of("name", "없음"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_001"));
    }

    private Map<String, Object> validCreateBody() {
        Map<String, Object> body = new HashMap<>();
        body.put("categoryId", figure.getId());
        body.put("name", "건담 RX-78 한정판");
        body.put("description", "일본 한정 건프라");
        body.put("thumbnailUrl", "https://example.com/gundam.jpg");
        body.put("itemCondition", "NEW");
        return body;
    }

    private long createdProductId() throws Exception {
        return createProduct(adminToken, validCreateBody())
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)
                .transform(this::dataAsLong);
    }

    private long dataAsLong(String body) {
        try {
            return objectMapper.readTree(body).get("data").asLong();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private ResultActions createProduct(String token, Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/admin/products")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions updateProduct(String token, long productId, Map<String, Object> body) throws Exception {
        return mockMvc.perform(patch("/api/admin/products/{id}", productId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    /** 다른 테스트에 영향이 없도록 FK 순서대로 지운다 */
    private void cleanUp() {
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
