package com.shop.domain.product;

import static com.shop.domain.product.ProductImageUploadIntegrationTest.file;
import static com.shop.domain.product.ProductImageUploadIntegrationTest.jpg;
import static com.shop.domain.product.ProductImageUploadIntegrationTest.png;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.util.FileSystemUtils;

/** 관리자 상품 이미지 순서 변경 (PUT /api/admin/products/{productId}/images/order) 통합 테스트 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.file.upload-dir=" + ProductImageReorderIntegrationTest.UPLOAD_DIR)
class ProductImageReorderIntegrationTest {

    /** 업로드·삭제 테스트와 폴더를 나눠 서로 지우지 않게 한다 (backend/build 아래라 커밋되지 않는다) */
    static final String UPLOAD_DIR = "build/test-uploads-reorder";

    private static final String PASSWORD = "password123";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired MemberRepository memberRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired GroupBuyRepository groupBuyRepository;

    Product product;
    Product otherProduct;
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
        Category category = categoryRepository.save(Category.create("피규어"));
        product = productRepository.save(Product.create(category, "한정판 로봇 피규어", "설명", null, ItemCondition.NEW));
        otherProduct = productRepository.save(Product.create(category, "다른 상품", "설명", null, ItemCondition.NEW));
    }

    @AfterEach
    void tearDown() throws IOException {
        cleanUp();
    }

    @Test
    @DisplayName("1. 정상: [3,1,2]로 바꾸면 200, 응답·상세 images가 새 순서이고 sortOrder는 1..3")
    void reorder() throws Exception {
        List<Image> images = uploadThree(product.getId());
        Image a = images.get(0);
        Image b = images.get(1);
        Image c = images.get(2);

        JsonNode data = data(reorder(adminToken, product.getId(), List.of(c.id(), a.id(), b.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true)));

        assertThat(ids(data)).containsExactly(c.id(), a.id(), b.id());
        assertThat(sortOrders(data)).containsExactly(1, 2, 3);
        assertThat(data.get(0).get("imageUrl").asText()).isEqualTo(c.url());
        mockMvc.perform(get("/api/products/{id}", product.getId()))
                .andExpect(jsonPath("$.data.images[0].imageId").value(c.id()))
                .andExpect(jsonPath("$.data.images[1].imageId").value(a.id()))
                .andExpect(jsonPath("$.data.images[2].imageId").value(b.id()))
                .andExpect(jsonPath("$.data.images[2].sortOrder").value(3));
    }

    @Test
    @DisplayName("2. 첫 사진이 바뀌면 썸네일도 바뀌어 상품 상세·상품 목록·공동구매 목록·공동구매 상세에 모두 반영")
    void thumbnailFollowsFirstImage() throws Exception {
        List<Image> images = uploadThree(product.getId());
        Image c = images.get(2);
        GroupBuy groupBuy = groupBuyRepository.save(GroupBuy.create(product, "일본", 45_000, 180_000, 38_000,
                new ShippingFeeTiers(12_000, 12_000, 9_000), 10, 900, 9,
                LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(10)));
        assertThat(thumbnailOf(product.getId())).isEqualTo(images.get(0).url());

        reorder(adminToken, product.getId(), List.of(c.id(), images.get(0).id(), images.get(1).id()))
                .andExpect(status().isOk());

        assertThat(thumbnailOf(product.getId())).isEqualTo(c.url());
        mockMvc.perform(get("/api/products/{id}", product.getId()))
                .andExpect(jsonPath("$.data.thumbnailUrl").value(c.url()));
        JsonNode cards = data(mockMvc.perform(get("/api/products").param("size", "100"))
                .andExpect(status().isOk())).get("content");
        JsonNode card = null;
        for (JsonNode node : cards) {
            if (node.get("productId").asLong() == product.getId()) {
                card = node;
            }
        }
        assertThat(card).as("상품 목록 카드").isNotNull();
        assertThat(card.get("thumbnailUrl").asText()).isEqualTo(c.url());
        mockMvc.perform(get("/api/group-buys").param("productId", String.valueOf(product.getId())))
                .andExpect(jsonPath("$.data.content[0].thumbnailUrl").value(c.url()));
        mockMvc.perform(get("/api/group-buys/{id}", groupBuy.getId()))
                .andExpect(jsonPath("$.data.thumbnailUrl").value(c.url()));
    }

    @Test
    @DisplayName("3. 삭제로 비어 있던 번호(1,3,5)가 1..3으로 다시 매겨진다")
    void renumbersGaps() throws Exception {
        List<Image> first = uploadThree(product.getId());
        List<Image> second = uploadThree(product.getId());
        for (Image image : List.of(first.get(1), second.get(0), second.get(2))) {
            deleteImage(product.getId(), image.id());
        }
        assertThat(sortOrdersInDb(product.getId())).containsExactly(1, 3, 5);

        JsonNode data = data(reorder(adminToken, product.getId(),
                List.of(first.get(0).id(), first.get(2).id(), second.get(1).id()))
                .andExpect(status().isOk()));

        assertThat(sortOrders(data)).containsExactly(1, 2, 3);
        assertThat(sortOrdersInDb(product.getId())).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("4. 썸네일이 사진 목록에 없는 주소(수정 API로 넣은 외부 주소)면 순서를 바꿔도 그대로")
    void keepsExternalThumbnail() throws Exception {
        List<Image> images = uploadThree(product.getId());
        updateThumbnail(product.getId(), "https://example.com/cover.jpg");

        reorder(adminToken, product.getId(), List.of(images.get(2).id(), images.get(1).id(), images.get(0).id()))
                .andExpect(status().isOk());

        assertThat(thumbnailOf(product.getId())).isEqualTo("https://example.com/cover.jpg");
    }

    @Test
    @DisplayName("5. 썸네일이 비어 있으면(null) 새 첫 사진이 썸네일이 된다")
    void emptyThumbnailBecomesFirst() throws Exception {
        List<Image> images = uploadThree(product.getId());
        updateThumbnail(product.getId(), "");
        assertThat(thumbnailOf(product.getId())).isNull();

        reorder(adminToken, product.getId(), List.of(images.get(1).id(), images.get(0).id(), images.get(2).id()))
                .andExpect(status().isOk());

        assertThat(thumbnailOf(product.getId())).isEqualTo(images.get(1).url());
    }

    @Test
    @DisplayName("6. 사진이 1장인 상품: [그 id] → 200, 그대로 (sortOrder 1, 썸네일 그대로)")
    void singleImage() throws Exception {
        List<Image> images = uploadThree(product.getId());
        deleteImage(product.getId(), images.get(1).id());
        deleteImage(product.getId(), images.get(2).id());

        JsonNode data = data(reorder(adminToken, product.getId(), List.of(images.get(0).id()))
                .andExpect(status().isOk()));

        assertThat(ids(data)).containsExactly(images.get(0).id());
        assertThat(sortOrders(data)).containsExactly(1);
        assertThat(thumbnailOf(product.getId())).isEqualTo(images.get(0).url());
    }

    @Test
    @DisplayName("7. 없는 상품 → 404 PRODUCT_001")
    void productNotFound() throws Exception {
        List<Image> images = uploadThree(product.getId());

        reorder(adminToken, 999_999L, List.of(images.get(0).id(), images.get(1).id(), images.get(2).id()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_001"));
    }

    @Test
    @DisplayName("8. 다른 상품의 사진 id·없는 id → 404 PRODUCT_004 (개수가 맞아도), 순서·썸네일 그대로")
    void foreignOrUnknownImage() throws Exception {
        List<Image> mine = uploadThree(product.getId());
        Image others = uploadThree(otherProduct.getId()).get(0);

        reorder(adminToken, product.getId(), List.of(mine.get(2).id(), mine.get(0).id(), others.id()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_004"));
        reorder(adminToken, product.getId(), List.of(mine.get(2).id(), mine.get(0).id(), 999_999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_004"));

        assertUnchanged(mine);
        assertThat(sortOrdersInDb(otherProduct.getId())).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("9. 중복 id → 400 PRODUCT_005, 빠진 id → 409 PRODUCT_006, 순서·썸네일 그대로")
    void duplicatedOrMissing() throws Exception {
        List<Image> mine = uploadThree(product.getId());

        reorder(adminToken, product.getId(), List.of(mine.get(2).id(), mine.get(2).id(), mine.get(0).id()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRODUCT_005"));
        reorder(adminToken, product.getId(), List.of(mine.get(2).id(), mine.get(0).id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_006"));

        assertUnchanged(mine);
    }

    @Test
    @DisplayName("10. 다른 상품의 id와 빠진 id가 함께 있으면 PRODUCT_006이 아니라 404 PRODUCT_004 (검사 순서)")
    void foreignCheckedBeforeMissing() throws Exception {
        List<Image> mine = uploadThree(product.getId());
        Image others = uploadThree(otherProduct.getId()).get(0);

        reorder(adminToken, product.getId(), List.of(mine.get(0).id(), others.id()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_004"));

        assertUnchanged(mine);
    }

    @Test
    @DisplayName("11. 빈 배열·imageIds 없음·null 요소 → 400 COMMON_001")
    void invalidBody() throws Exception {
        List<Image> mine = uploadThree(product.getId());

        for (String body : List.of("{\"imageIds\":[]}", "{}", "{\"imageIds\":[" + mine.get(0).id() + ",null]}")) {
            reorderRaw(adminToken, product.getId(), body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_001"))
                    .andExpect(jsonPath("$.message").value(containsString("imageIds")));
        }

        assertUnchanged(mine);
    }

    @Test
    @DisplayName("12. 일반 회원 403 AUTH_004, 로그인 안 함 401 AUTH_005 (순서 그대로)")
    void adminOnly() throws Exception {
        List<Image> mine = uploadThree(product.getId());
        List<Long> reversed = List.of(mine.get(2).id(), mine.get(1).id(), mine.get(0).id());

        reorder(userToken, product.getId(), reversed)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        reorder(null, product.getId(), reversed)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));

        assertUnchanged(mine);
    }

    // ---- 요청 ----

    record Image(long id, String url, int sortOrder) {
    }

    /** jpg·png·jpg 3장을 올리고 응답 순서대로 돌려준다 */
    private List<Image> uploadThree(Long productId) throws Exception {
        MockMultipartFile[] files = {file("a.jpg", "image/jpeg", jpg(10)), file("b.png", "image/png", png(10)),
                file("c.jpg", "image/jpeg", jpg(20))};
        MockMultipartHttpServletRequestBuilder request = multipart("/api/admin/products/{id}/images", productId);
        for (MockMultipartFile file : files) {
            request.file(file);
        }
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken);
        JsonNode data = data(mockMvc.perform(request).andExpect(status().isCreated()));
        List<Image> images = new ArrayList<>();
        data.forEach(node -> images.add(new Image(node.get("imageId").asLong(), node.get("imageUrl").asText(),
                node.get("sortOrder").asInt())));
        return images;
    }

    private ResultActions reorder(String token, Long productId, List<Long> imageIds) throws Exception {
        return reorderRaw(token, productId, objectMapper.writeValueAsString(Map.of("imageIds", imageIds)));
    }

    private ResultActions reorderRaw(String token, Long productId, String body) throws Exception {
        MockHttpServletRequestBuilder request = put("/api/admin/products/{productId}/images/order", productId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private void deleteImage(Long productId, Long imageId) throws Exception {
        mockMvc.perform(delete("/api/admin/products/{productId}/images/{imageId}", productId, imageId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    private void updateThumbnail(Long productId, String thumbnailUrl) throws Exception {
        mockMvc.perform(patch("/api/admin/products/{id}", productId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("thumbnailUrl", thumbnailUrl))))
                .andExpect(status().isOk());
    }

    private JsonNode data(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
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

    // ---- 확인·정리 ----

    private static List<Long> ids(JsonNode data) {
        List<Long> ids = new ArrayList<>();
        data.forEach(node -> ids.add(node.get("imageId").asLong()));
        return ids;
    }

    private static List<Integer> sortOrders(JsonNode data) {
        List<Integer> sortOrders = new ArrayList<>();
        data.forEach(node -> sortOrders.add(node.get("sortOrder").asInt()));
        return sortOrders;
    }

    /** 실패한 요청 뒤: 올린 순서(sortOrder 1..3)와 썸네일(첫 장)이 그대로인지 */
    private void assertUnchanged(List<Image> uploaded) {
        List<Long> idsInDb = jdbcTemplate.queryForList(
                "select image_id from product_image where product_id = ? order by sort_order", Long.class,
                product.getId());
        assertThat(idsInDb).containsExactlyElementsOf(uploaded.stream().map(Image::id).toList());
        assertThat(sortOrdersInDb(product.getId())).containsExactly(1, 2, 3);
        assertThat(thumbnailOf(product.getId())).isEqualTo(uploaded.get(0).url());
    }

    private List<Integer> sortOrdersInDb(Long productId) {
        return jdbcTemplate.queryForList(
                "select sort_order from product_image where product_id = ? order by sort_order", Integer.class,
                productId);
    }

    private String thumbnailOf(Long productId) {
        return jdbcTemplate.queryForObject("select thumbnail_url from product where product_id = ?", String.class,
                productId);
    }

    private void cleanUp() throws IOException {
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
        FileSystemUtils.deleteRecursively(Path.of(UPLOAD_DIR));
    }
}
