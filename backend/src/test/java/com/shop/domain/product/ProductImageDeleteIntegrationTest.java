package com.shop.domain.product;

import static com.shop.domain.product.ProductImageUploadIntegrationTest.file;
import static com.shop.domain.product.ProductImageUploadIntegrationTest.jpg;
import static com.shop.domain.product.ProductImageUploadIntegrationTest.png;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductImageRepository;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.global.file.FileStorageService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.util.FileSystemUtils;

/** 관리자 상품 이미지 삭제 (DELETE /api/admin/products/{productId}/images/{imageId}) 통합 테스트 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.file.upload-dir=" + ProductImageDeleteIntegrationTest.UPLOAD_DIR)
class ProductImageDeleteIntegrationTest {

    /** 업로드 테스트와 폴더를 나눠 서로 지우지 않게 한다 (backend/build 아래라 커밋되지 않는다) */
    static final String UPLOAD_DIR = "build/test-uploads-delete";

    private static final String PASSWORD = "password123";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired MemberRepository memberRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired ProductImageRepository productImageRepository;
    /** 실제 저장소를 그대로 쓰되, 삭제 실패 상황만 만들어 본다 */
    @MockitoSpyBean FileStorageService fileStorageService;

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
    @DisplayName("1. 썸네일이 아닌 이미지 삭제 → 200, 남은 이미지 목록 응답, DB 기록·실제 파일 삭제, 썸네일·남은 순서 그대로")
    void deleteNonThumbnail() throws Exception {
        List<Image> images = uploadThree(product.getId());
        Image second = images.get(1);

        JsonNode data = data(deleteImage(adminToken, product.getId(), second.id())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true)));

        assertThat(data).hasSize(2);
        assertThat(data.get(0).get("imageId").asLong()).isEqualTo(images.get(0).id());
        assertThat(data.get(1).get("imageId").asLong()).isEqualTo(images.get(2).id());
        assertThat(data.get(1).get("sortOrder").asInt()).isEqualTo(3);
        assertThat(productImageRepository.existsById(second.id())).isFalse();
        assertThat(storedPath(second.url())).doesNotExist();
        assertThat(storedPath(images.get(0).url())).exists();
        assertThat(thumbnailOf(product.getId())).isEqualTo(images.get(0).url());

        mockMvc.perform(get("/api/products/{id}", product.getId()))
                .andExpect(jsonPath("$.data.images.length()").value(2))
                .andExpect(jsonPath("$.data.thumbnailUrl").value(images.get(0).url()));
    }

    @Test
    @DisplayName("2. 썸네일 이미지 삭제 → 남은 이미지 중 첫 번째(sortOrder 가장 작은 것)가 썸네일, 마지막 한 장까지 지우면 null")
    void deleteThumbnail() throws Exception {
        List<Image> images = uploadThree(product.getId());

        deleteImage(adminToken, product.getId(), images.get(0).id()).andExpect(status().isOk());
        assertThat(thumbnailOf(product.getId())).isEqualTo(images.get(1).url());

        // 새 썸네일(2번째)을 지우면 남은 첫 장(3번째)
        deleteImage(adminToken, product.getId(), images.get(1).id()).andExpect(status().isOk());
        assertThat(thumbnailOf(product.getId())).isEqualTo(images.get(2).url());

        JsonNode data = data(deleteImage(adminToken, product.getId(), images.get(2).id()).andExpect(status().isOk()));
        assertThat(data).isEmpty();
        assertThat(thumbnailOf(product.getId())).isNull();
        assertThat(storedFiles(product.getId())).isEmpty();
        mockMvc.perform(get("/api/products/{id}", product.getId()))
                .andExpect(jsonPath("$.data.images.length()").value(0))
                .andExpect(jsonPath("$.data.thumbnailUrl").doesNotExist());
    }

    @Test
    @DisplayName("3. 모두 지운 뒤 다시 올리면 sortOrder는 1부터, 첫 장이 썸네일 (운영 시연 이미지 교체 순서)")
    void reuploadStartsFromOne() throws Exception {
        for (Image image : uploadThree(product.getId())) {
            deleteImage(adminToken, product.getId(), image.id()).andExpect(status().isOk());
        }

        List<Image> again = uploadThree(product.getId());

        assertThat(again).extracting(Image::sortOrder).containsExactly(1, 2, 3);
        assertThat(thumbnailOf(product.getId())).isEqualTo(again.get(0).url());
        mockMvc.perform(get("/api/products/{id}", product.getId()))
                .andExpect(jsonPath("$.data.images[0].sortOrder").value(1))
                .andExpect(jsonPath("$.data.images[0].imageUrl").value(again.get(0).url()))
                .andExpect(jsonPath("$.data.images[2].sortOrder").value(3));
    }

    @Test
    @DisplayName("4. 썸네일이 이미지 목록에 없는 주소(수정 API로 넣은 외부 주소)면 이미지를 지워도 썸네일은 그대로")
    void keepsExternalThumbnail() throws Exception {
        List<Image> images = uploadThree(product.getId());
        mockMvc.perform(patch("/api/admin/products/{id}", product.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"thumbnailUrl\":\"https://example.com/cover.jpg\"}"))
                .andExpect(status().isOk());

        deleteImage(adminToken, product.getId(), images.get(0).id()).andExpect(status().isOk());

        assertThat(thumbnailOf(product.getId())).isEqualTo("https://example.com/cover.jpg");
    }

    @Test
    @DisplayName("5. 다른 상품의 이미지 id → 404 PRODUCT_004, 없는 이미지 id → 404 PRODUCT_004, 없는 상품 → 404 PRODUCT_001 (아무것도 안 지움)")
    void notFound() throws Exception {
        List<Image> mine = uploadThree(product.getId());
        Image others = uploadThree(otherProduct.getId()).get(0);

        deleteImage(adminToken, product.getId(), others.id())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_004"));
        deleteImage(adminToken, product.getId(), 999_999L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_004"));
        deleteImage(adminToken, 999_999L, mine.get(0).id())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_001"));

        assertThat(productImageRepository.count()).isEqualTo(6);
        assertThat(storedPath(others.url())).exists();
        assertThat(thumbnailOf(otherProduct.getId())).isEqualTo(others.url());
    }

    @Test
    @DisplayName("6. 실제 파일 삭제가 실패해도(커밋 뒤) DB 기록은 지워지고 썸네일도 바뀌며 200")
    void fileDeleteFailureKeepsDbDelete() throws Exception {
        List<Image> images = uploadThree(product.getId());
        doThrow(new IllegalStateException("storage down")).when(fileStorageService).delete(images.get(0).url());

        deleteImage(adminToken, product.getId(), images.get(0).id()).andExpect(status().isOk());

        verify(fileStorageService).delete(images.get(0).url());
        assertThat(productImageRepository.existsById(images.get(0).id())).isFalse();
        assertThat(thumbnailOf(product.getId())).isEqualTo(images.get(1).url());
        assertThat(storedPath(images.get(0).url())).as("삭제 실패라 파일은 남는다").exists();
    }

    @Test
    @DisplayName("7. 일반 회원 403 AUTH_004, 로그인 안 함 401 AUTH_005 (아무것도 안 지움)")
    void adminOnly() throws Exception {
        Image image = uploadThree(product.getId()).get(0);

        deleteImage(userToken, product.getId(), image.id())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        deleteImage(null, product.getId(), image.id())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));

        assertThat(productImageRepository.count()).isEqualTo(3);
        assertThat(storedPath(image.url())).exists();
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
        assertThat(images).allSatisfy(image -> assertThat(storedPath(image.url())).exists());
        return images;
    }

    private ResultActions deleteImage(String token, Long productId, Long imageId) throws Exception {
        MockHttpServletRequestBuilder request = delete("/api/admin/products/{productId}/images/{imageId}",
                productId, imageId);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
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

    private String thumbnailOf(Long productId) {
        return jdbcTemplate.queryForObject("select thumbnail_url from product where product_id = ?", String.class,
                productId);
    }

    private static Path storedPath(String url) {
        return Path.of(UPLOAD_DIR, url.substring("/uploads/".length()));
    }

    private static List<Path> storedFiles(Long productId) throws IOException {
        Path dir = Path.of(UPLOAD_DIR, "products", String.valueOf(productId));
        if (!Files.exists(dir)) {
            return List.of();
        }
        try (var files = Files.list(dir)) {
            return files.filter(Files::isRegularFile).toList();
        }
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
