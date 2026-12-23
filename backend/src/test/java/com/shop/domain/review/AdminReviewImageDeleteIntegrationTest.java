package com.shop.domain.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.review.entity.Review;
import com.shop.domain.review.repository.ReviewImageRepository;
import com.shop.domain.review.repository.ReviewRepository;
import com.shop.domain.review.service.AdminReviewService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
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
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.util.FileSystemUtils;

/**
 * 관리자 리뷰 사진 삭제 (DELETE /api/admin/reviews/{reviewId}/images/{imageId}) 통합 테스트.
 * 사진은 작성자가 본인 업로드 API로 올린 것을 쓴다 (실제 파일이 생기도록).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.file.upload-dir=" + AdminReviewImageDeleteIntegrationTest.UPLOAD_DIR)
class AdminReviewImageDeleteIntegrationTest {

    /** 테스트용 업로드 폴더 (backend/build 아래라 커밋되지 않는다) */
    static final String UPLOAD_DIR = "build/test-uploads-admin-review";

    private static final String PASSWORD = "password123";
    private static final String WRITER_NAME = "김작성";
    private static final String WRITER_EMAIL = "writer@test.com";
    private static final String WRITER_PHONE = "010-3333-4444";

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

    @Autowired
    ProductRepository productRepository;

    @Autowired
    ReviewRepository reviewRepository;

    @Autowired
    ReviewImageRepository reviewImageRepository;

    Member admin;
    Review review;
    Review otherReview;
    String adminToken;
    String writerToken;
    String userToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        admin = memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        Member writer = memberRepository.save(Member.createUser(WRITER_EMAIL, passwordEncoder.encode(PASSWORD),
                WRITER_NAME, "작성자닉", WRITER_PHONE));
        Member user = memberRepository.save(Member.createUser("user@test.com", passwordEncoder.encode(PASSWORD),
                "일반회원", "일반닉", "010-5555-6666"));
        adminToken = login("admin@test.com");
        writerToken = login(WRITER_EMAIL);
        userToken = login("user@test.com");
        Category category = categoryRepository.save(Category.create("피규어"));
        Product product = productRepository.save(Product.create(category, "한정판 피규어", "설명", null,
                ItemCondition.NEW));
        review = reviewRepository.save(Review.create(writer, product, 1001L, 5, "사진이 있는 리뷰"));
        otherReview = reviewRepository.save(Review.create(user, product, 1002L, 4, "다른 리뷰"));
    }

    @AfterEach
    void tearDown() throws IOException {
        cleanUp();
    }

    @Test
    @DisplayName("1. 관리자 삭제 성공: 200 남은 사진 목록(순서 번호 유지), 사진 행·파일 삭제, 리뷰 글·다른 사진은 남음, 로그에 관리자·리뷰·사진 id와 시각만")
    void adminDeletes() throws Exception {
        JsonNode images = upload(writerToken, review.getId(), 3);
        long deletedId = images.get(1).get("imageId").asLong();
        Path deletedFile = stored(images.get(1).get("imageUrl").asText());
        assertThat(deletedFile).exists();
        ListAppender<ILoggingEvent> logs = captureLogs();

        try {
            adminDelete(adminToken, review.getId(), deletedId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].imageId").value(images.get(0).get("imageId").asLong()))
                    .andExpect(jsonPath("$.data[0].sortOrder").value(1))
                    .andExpect(jsonPath("$.data[1].imageId").value(images.get(2).get("imageId").asLong()))
                    .andExpect(jsonPath("$.data[1].sortOrder").value(3));
        } finally {
            ((Logger) LoggerFactory.getLogger(AdminReviewService.class)).detachAppender(logs);
        }

        assertThat(reviewImageRepository.existsById(deletedId)).isFalse();
        assertThat(reviewImageRepository.countByReviewId(review.getId())).isEqualTo(2);
        assertThat(deletedFile).doesNotExist();
        assertThat(stored(images.get(0).get("imageUrl").asText())).exists();
        assertThat(stored(images.get(2).get("imageUrl").asText())).exists();

        // 리뷰 글(별점·내용)은 그대로, 상품 리뷰 목록에도 남은 사진 2장으로 나온다
        Review kept = reviewRepository.findById(review.getId()).orElseThrow();
        assertThat(kept.getContent()).isEqualTo("사진이 있는 리뷰");
        assertThat(kept.getRating()).isEqualTo(5);
        JsonNode listed = data(mockMvc.perform(get("/api/products/{id}/reviews", kept.getProduct().getId())));
        JsonNode listedReview = null;
        for (JsonNode item : listed.get("content")) {
            if (item.get("reviewId").asLong() == review.getId()) {
                listedReview = item;
            }
        }
        assertThat(listedReview).isNotNull();
        assertThat(listedReview.get("imageUrls")).hasSize(2);

        List<String> messages = logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0)).contains("adminId=" + admin.getId(), "reviewId=" + review.getId(),
                "imageId=" + deletedId, "deletedAt=");
        assertThat(messages.get(0)).doesNotContain(WRITER_NAME, WRITER_EMAIL, WRITER_PHONE, "작성자닉",
                "/uploads", "사진이 있는 리뷰");
    }

    @Test
    @DisplayName("2. 일반 회원은 403 AUTH_004 (리뷰 작성자 본인이어도 관리자 API는 불가), 사진·파일 그대로")
    void userForbidden() throws Exception {
        JsonNode images = upload(writerToken, review.getId(), 1);
        long imageId = images.get(0).get("imageId").asLong();

        for (String token : List.of(userToken, writerToken)) {
            adminDelete(token, review.getId(), imageId)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("AUTH_004"));
        }
        assertThat(reviewImageRepository.existsById(imageId)).isTrue();
        assertThat(stored(images.get(0).get("imageUrl").asText())).exists();
    }

    @Test
    @DisplayName("3. 로그인 안 하면 401 AUTH_005, 사진 그대로")
    void unauthenticated() throws Exception {
        long imageId = upload(writerToken, review.getId(), 1).get(0).get("imageId").asLong();

        adminDelete(null, review.getId(), imageId)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
        assertThat(reviewImageRepository.existsById(imageId)).isTrue();
    }

    @Test
    @DisplayName("4. 없는 리뷰는 404 REVIEW_001")
    void reviewNotFound() throws Exception {
        long imageId = upload(writerToken, review.getId(), 1).get(0).get("imageId").asLong();

        adminDelete(adminToken, 999_999L, imageId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REVIEW_001"));
        assertThat(reviewImageRepository.existsById(imageId)).isTrue();
    }

    @Test
    @DisplayName("5. 다른 리뷰의 사진 ID·없는 사진 ID는 404 REVIEW_005, 그 사진과 파일은 그대로")
    void imageOfOtherReview() throws Exception {
        JsonNode othersImages = upload(userToken, otherReview.getId(), 1);
        long othersImageId = othersImages.get(0).get("imageId").asLong();

        adminDelete(adminToken, review.getId(), othersImageId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REVIEW_005"));
        adminDelete(adminToken, review.getId(), 999_999L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REVIEW_005"));
        assertThat(reviewImageRepository.existsById(othersImageId)).isTrue();
        assertThat(stored(othersImages.get(0).get("imageUrl").asText())).exists();
    }

    @Test
    @DisplayName("6. Swagger: Admin - Review 태그, 전역 자물쇠, 401·403·404(REVIEW_001·REVIEW_005) 설명, 관리자 id는 파라미터로 안 보임")
    void swaggerDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode operation = objectMapper.readTree(body)
                .at("/paths/~1api~1admin~1reviews~1{reviewId}~1images~1{imageId}/delete");

        assertThat(operation.isMissingNode()).isFalse();
        assertThat(operation.get("tags").get(0).asText()).isEqualTo("Admin - Review");
        assertThat(operation.has("security")).as("전역 bearerAuth(자물쇠) 유지").isFalse();
        assertThat(operation.get("description").asText()).contains("리뷰 글", "DELETE /api/reviews");
        assertThat(operation.at("/responses/401/description").asText()).contains("AUTH_005");
        assertThat(operation.at("/responses/403/description").asText()).contains("AUTH_004");
        assertThat(operation.at("/responses/404/description").asText()).contains("REVIEW_001", "REVIEW_005");
        List<String> parameters = operation.get("parameters").findValuesAsText("name");
        assertThat(parameters).containsExactlyInAnyOrder("reviewId", "imageId");
    }

    // ---- 도우미 ----

    /** 작성자 본인 업로드 API로 jpg를 count장 올리고 사진 목록을 돌려준다 */
    private JsonNode upload(String token, Long reviewId, int count) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart("/api/reviews/{reviewId}/images", reviewId);
        for (int i = 0; i < count; i++) {
            request.file(new MockMultipartFile("files", "photo" + i + ".jpg", "image/jpeg",
                    ReviewImageIntegrationTest.jpg(50 + i)));
        }
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        return data(mockMvc.perform(request).andExpect(status().isOk()));
    }

    private ResultActions adminDelete(String token, Long reviewId, Long imageId) throws Exception {
        var request = delete("/api/admin/reviews/{reviewId}/images/{imageId}", reviewId, imageId);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private static Path stored(String url) {
        return Path.of(UPLOAD_DIR, url.substring("/uploads/".length()));
    }

    private static ListAppender<ILoggingEvent> captureLogs() {
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        ((Logger) LoggerFactory.getLogger(AdminReviewService.class)).addAppender(appender);
        return appender;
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

    /** FK 순서대로 지운다 (리뷰 사진 → 리뷰). 다른 통합 테스트가 남긴 데이터도 함께 */
    private void cleanUp() throws IOException {
        jdbcTemplate.update("delete from review_image");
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
