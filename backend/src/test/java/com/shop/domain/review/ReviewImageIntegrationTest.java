package com.shop.domain.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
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
import com.shop.domain.review.dto.MyReviewResponse;
import com.shop.domain.review.dto.ReviewResponse;
import com.shop.domain.review.entity.Review;
import com.shop.domain.review.entity.ReviewImage;
import com.shop.domain.review.repository.ReviewImageRepository;
import com.shop.domain.review.repository.ReviewRepository;
import com.shop.domain.review.service.ReviewImageService;
import com.shop.domain.review.service.ReviewService;
import com.shop.global.response.PageResponse;
import jakarta.persistence.EntityManagerFactory;
import com.shop.global.exception.CustomException;
import com.shop.global.file.FileStorageService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.util.FileSystemUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * 리뷰 사진 업로드·삭제 (POST/DELETE /api/reviews/{reviewId}/images) 통합 테스트.
 * 리뷰는 저장소로 직접 만든다 (구매 확정 흐름은 ReviewPurchaseIntegrationTest에서 확인).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.file.upload-dir=" + ReviewImageIntegrationTest.UPLOAD_DIR)
class ReviewImageIntegrationTest {

    /** 테스트용 업로드 폴더 (backend/build 아래라 커밋되지 않는다) */
    static final String UPLOAD_DIR = "build/test-uploads-review";

    private static final String PASSWORD = "password123";
    private static final int MB = 1024 * 1024;
    private static final String UUID_NAME = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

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

    @Autowired
    ReviewImageService reviewImageService;

    @Autowired
    ReviewService reviewService;

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @MockitoSpyBean
    FileStorageService fileStorageService;

    Member me;
    Member other;
    Product product;
    Review myReview;
    Review otherReview;
    String myToken;
    String otherToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        me = memberRepository.save(Member.createUser("me@test.com", passwordEncoder.encode(PASSWORD),
                "나", "내닉네임", "010-1111-1111"));
        other = memberRepository.save(Member.createUser("other@test.com", passwordEncoder.encode(PASSWORD),
                "다른사람", "다른닉", "010-2222-2222"));
        myToken = login("me@test.com");
        otherToken = login("other@test.com");
        Category category = categoryRepository.save(Category.create("피규어"));
        product = productRepository.save(Product.create(category, "한정판 피규어", "설명", null, ItemCondition.NEW));
        myReview = reviewRepository.save(Review.create(me, product, 1001L, 5, "좋아요"));
        otherReview = reviewRepository.save(Review.create(other, product, 1002L, 4, "남의 리뷰"));
    }

    @AfterEach
    void tearDown() throws IOException {
        statistics().setStatisticsEnabled(false);
        cleanUp();
    }

    @Test
    @DisplayName("1. 본인 리뷰에 jpg·png·webp 3장 → 200, 순서 1~3, /uploads/reviews/{reviewId}/UUID 파일로 저장, 주소로 열림")
    void upload() throws Exception {
        byte[] jpg = jpg(100);
        JsonNode data = data(upload(myToken, myReview.getId(),
                file("a 1.jpg", "image/jpeg", jpg), file("b.PNG", "image/png", png(100)),
                file("c.webp", "image/webp", webp(100)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true)));

        assertThat(data).hasSize(3);
        assertThat(data.findValuesAsText("sortOrder")).containsExactly("1", "2", "3");
        String prefix = "/uploads/reviews/" + myReview.getId() + "/" + UUID_NAME;
        assertThat(data.get(0).get("imageUrl").asText()).matches(prefix + "\\.jpg");
        assertThat(data.get(1).get("imageUrl").asText()).matches(prefix + "\\.png");
        assertThat(data.get(2).get("imageUrl").asText()).matches(prefix + "\\.webp");
        for (JsonNode image : data) {
            assertThat(image.get("imageId").asLong()).isPositive();
            assertThat(stored(image.get("imageUrl").asText())).exists();
        }
        assertThat(reviewImageRepository.countByReviewId(myReview.getId())).isEqualTo(3);
        mockMvc.perform(get(data.get(0).get("imageUrl").asText()))
                .andExpect(status().isOk())
                .andExpect(content().bytes(jpg));
    }

    @Test
    @DisplayName("2. 추가 업로드는 기존 사진 뒤(4·5번)에 붙고, 응답은 그 리뷰의 사진 전체 목록")
    void appendAfterExisting() throws Exception {
        upload(myToken, myReview.getId(), jpgs(3)).andExpect(status().isOk());

        JsonNode data = data(upload(myToken, myReview.getId(), jpgs(2)).andExpect(status().isOk()));

        assertThat(data.findValuesAsText("sortOrder")).containsExactly("1", "2", "3", "4", "5");
    }

    @Test
    @DisplayName("3. 합계 6장째(이미 5장에 1장, 또는 3장에 3장)는 400 COMMON_001, 새 파일·행은 남지 않음")
    void maxFivePerReview() throws Exception {
        upload(myToken, myReview.getId(), jpgs(3)).andExpect(status().isOk());

        upload(myToken, myReview.getId(), jpgs(3))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value("files: 리뷰 사진은 5장까지 올릴 수 있습니다. (지금 3장)"));
        assertThat(reviewImageRepository.countByReviewId(myReview.getId())).isEqualTo(3);
        assertThat(storedFiles(myReview.getId())).hasSize(3);

        upload(myToken, myReview.getId(), jpgs(2)).andExpect(status().isOk());
        upload(myToken, myReview.getId(), jpgs(1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        upload(myToken, otherReviewSafeId(), jpgs(6))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        assertThat(reviewImageRepository.countByReviewId(myReview.getId())).isEqualTo(5);
        assertThat(storedFiles(myReview.getId())).hasSize(5);
    }

    @Test
    @DisplayName("4. 형식이 틀린 파일(텍스트 내용의 .jpg, gif, 시그니처 불일치)은 400 PRODUCT_002, 정상 파일과 섞여도 아무것도 저장 안 됨")
    void unsupportedType() throws Exception {
        for (MockMultipartFile bad : List.of(
                file("a.jpg", "image/jpeg", "hello, not an image".getBytes(StandardCharsets.UTF_8)),
                file("a.gif", "image/gif", "GIF89a-------".getBytes(StandardCharsets.US_ASCII)),
                file("a.jpg", "image/jpeg", png(10)))) {
            upload(myToken, myReview.getId(), file("ok.jpg", "image/jpeg", jpg(10)), bad)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("PRODUCT_002"))
                    .andExpect(jsonPath("$.message").value("files[1]: 지원하지 않는 이미지 형식입니다."));
        }
        assertNothingSaved(myReview.getId());
    }

    @Test
    @DisplayName("5. 5MB 넘는 파일이 서비스까지 오면 400 PRODUCT_003 (Spring 업로드 제한 뒤의 안전장치)")
    void tooLarge() throws Exception {
        // MockMvc는 Spring 업로드 제한(max-file-size)을 적용하지 않아서 서비스 검사까지 온다
        upload(myToken, myReview.getId(), file("big.jpg", "image/jpeg", jpg(5 * MB + 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRODUCT_003"));
        assertNothingSaved(myReview.getId());
    }

    @Test
    @DisplayName("6. 파일 없음·빈 파일(0바이트)은 400 COMMON_001")
    void noFileOrEmpty() throws Exception {
        upload(myToken, myReview.getId())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value("files: 사진 파일을 1개 이상 올려 주세요."));
        upload(myToken, myReview.getId(), file("empty.jpg", "image/jpeg", new byte[0]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value("files[0]: 빈 파일입니다."));
        assertNothingSaved(myReview.getId());
    }

    @Test
    @DisplayName("7. 다른 회원 리뷰에 업로드 → 403 REVIEW_004, 파일·행 모두 생기지 않음")
    void uploadToOthersReview() throws Exception {
        upload(myToken, otherReview.getId(), jpgs(1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REVIEW_004"));
        assertNothingSaved(otherReview.getId());
    }

    @Test
    @DisplayName("8. 다른 회원 리뷰의 사진 삭제 → 403 REVIEW_004, 사진·파일 그대로")
    void deleteOthersImage() throws Exception {
        JsonNode images = data(upload(otherToken, otherReview.getId(), jpgs(1)).andExpect(status().isOk()));
        long imageId = images.get(0).get("imageId").asLong();

        deleteImage(myToken, otherReview.getId(), imageId)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REVIEW_004"));
        assertThat(reviewImageRepository.existsById(imageId)).isTrue();
        assertThat(stored(images.get(0).get("imageUrl").asText())).exists();
    }

    @Test
    @DisplayName("9. 내 리뷰 경로에 남의 사진 ID → 404 REVIEW_005, 없는 사진 ID → 404 REVIEW_005 (아무것도 안 지움)")
    void deleteImageOfOtherReviewViaMyReview() throws Exception {
        long othersImageId = data(upload(otherToken, otherReview.getId(), jpgs(1)).andExpect(status().isOk()))
                .get(0).get("imageId").asLong();

        deleteImage(myToken, myReview.getId(), othersImageId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REVIEW_005"));
        deleteImage(myToken, myReview.getId(), 999_999L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REVIEW_005"));
        assertThat(reviewImageRepository.existsById(othersImageId)).isTrue();
    }

    @Test
    @DisplayName("10. 없는 리뷰 404 REVIEW_001, 로그인 안 함 401, 관리자 403 AUTH_004 (업로드·삭제 모두)")
    void notFoundAndAuth() throws Exception {
        upload(myToken, 999_999L, jpgs(1))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REVIEW_001"));
        deleteImage(myToken, 999_999L, 1L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REVIEW_001"));

        upload(null, myReview.getId(), jpgs(1)).andExpect(status().isUnauthorized());
        deleteImage(null, myReview.getId(), 1L).andExpect(status().isUnauthorized());

        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        String adminToken = login("admin@test.com");
        upload(adminToken, myReview.getId(), jpgs(1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        deleteImage(adminToken, myReview.getId(), 1L)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        assertNothingSaved(myReview.getId());
    }

    @Test
    @DisplayName("11. 사진 한 장 삭제 → 200, 남은 목록(순서 번호 그대로), DB 행과 실제 파일 삭제")
    void deleteOne() throws Exception {
        JsonNode images = data(upload(myToken, myReview.getId(), jpgs(3)).andExpect(status().isOk()));
        long middleId = images.get(1).get("imageId").asLong();
        String middleUrl = images.get(1).get("imageUrl").asText();

        JsonNode remaining = data(deleteImage(myToken, myReview.getId(), middleId).andExpect(status().isOk()));

        assertThat(remaining.findValuesAsText("sortOrder")).containsExactly("1", "3");
        assertThat(remaining.findValuesAsText("imageId")).containsExactly(
                images.get(0).get("imageId").asText(), images.get(2).get("imageId").asText());
        assertThat(reviewImageRepository.existsById(middleId)).isFalse();
        assertThat(stored(middleUrl)).doesNotExist();
        assertThat(storedFiles(myReview.getId())).hasSize(2);
    }

    @Test
    @DisplayName("12. 리뷰 삭제 → 사진 행과 실제 파일 모두 삭제, 상품 평점·리뷰 수 갱신(기존 동작 유지), 다른 리뷰 사진은 그대로")
    void deleteReviewRemovesImages() throws Exception {
        JsonNode mine = data(upload(myToken, myReview.getId(), jpgs(3)).andExpect(status().isOk()));
        JsonNode others = data(upload(otherToken, otherReview.getId(), jpgs(1)).andExpect(status().isOk()));

        mockMvc.perform(delete("/api/reviews/{reviewId}", myReview.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken))
                .andExpect(status().isOk());

        assertThat(reviewRepository.existsById(myReview.getId())).isFalse();
        assertThat(reviewImageRepository.countByReviewId(myReview.getId())).isZero();
        for (JsonNode image : mine) {
            assertThat(stored(image.get("imageUrl").asText())).doesNotExist();
        }
        assertThat(storedFiles(myReview.getId())).isEmpty();
        assertThat(reviewImageRepository.countByReviewId(otherReview.getId())).isEqualTo(1);
        assertThat(stored(others.get(0).get("imageUrl").asText())).exists();
        mockMvc.perform(get("/api/products/{productId}", product.getId()))
                .andExpect(jsonPath("$.data.reviewCount").value(1))
                .andExpect(jsonPath("$.data.avgRating").value(4.0));
    }

    @Test
    @DisplayName("12-1. 사진 없는 리뷰 삭제, 남의 리뷰 삭제 시도(403 REVIEW_004 → 사진·파일 그대로)도 기존대로 동작")
    void deleteReviewWithoutImagesAndOthers() throws Exception {
        JsonNode others = data(upload(otherToken, otherReview.getId(), jpgs(2)).andExpect(status().isOk()));

        mockMvc.perform(delete("/api/reviews/{reviewId}", otherReview.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REVIEW_004"));
        assertThat(reviewImageRepository.countByReviewId(otherReview.getId())).isEqualTo(2);
        assertThat(storedFiles(otherReview.getId())).hasSize(2);

        mockMvc.perform(delete("/api/reviews/{reviewId}", myReview.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken))
                .andExpect(status().isOk());
        assertThat(reviewRepository.existsById(myReview.getId())).isFalse();
        assertThat(stored(others.get(0).get("imageUrl").asText())).exists();
    }

    @Test
    @DisplayName("14. 커밋 뒤 실제 파일 삭제가 실패해도 DB 삭제는 유지되고 200, 경고 로그만 남음")
    void fileDeleteFailureKeepsDbDelete() throws Exception {
        JsonNode images = data(upload(myToken, myReview.getId(), jpgs(1)).andExpect(status().isOk()));
        long imageId = images.get(0).get("imageId").asLong();
        String url = images.get(0).get("imageUrl").asText();
        doThrow(new IllegalStateException("storage down")).when(fileStorageService).delete(url);
        ListAppender<ILoggingEvent> logs = captureLogs();

        try {
            deleteImage(myToken, myReview.getId(), imageId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        } finally {
            ((Logger) LoggerFactory.getLogger(ReviewImageService.class)).detachAppender(logs);
        }

        assertThat(reviewImageRepository.existsById(imageId)).isFalse();
        assertThat(stored(url)).as("삭제 실패로 파일만 남음").exists();
        assertThat(logs.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("파일 삭제 실패", url);
        });
    }

    @Test
    @DisplayName("15. 동시 업로드 두 요청(각 3장, 기존 0장) → 한쪽만 성공하고 다른 쪽은 COMMON_001, 합계 3장(5장 이하)")
    void concurrentUploadsRespectLimit() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<String> task = () -> {
            start.await();
            try {
                reviewImageService.uploadImages(me.getId(), myReview.getId(), multipartJpgs(3));
                return "OK";
            } catch (CustomException e) {
                return e.getErrorCode().getCode();
            }
        };
        List<Future<String>> results = new ArrayList<>();
        try {
            results.add(executor.submit(task));
            results.add(executor.submit(task));
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get(30, TimeUnit.SECONDS));
            }
            assertThat(outcomes).containsExactlyInAnyOrder("OK", "COMMON_001");
        } finally {
            executor.shutdownNow();
        }
        assertThat(reviewImageRepository.countByReviewId(myReview.getId())).isEqualTo(3);
        assertThat(storedFiles(myReview.getId())).hasSize(3);
    }

    @Test
    @DisplayName("16. 상품 리뷰 목록·내 리뷰 목록·리뷰 수정 응답에 imageUrls·images가 순서대로, 사진 없는 리뷰는 [] (null 아님)")
    void imagesInResponses() throws Exception {
        JsonNode uploaded = data(upload(myToken, myReview.getId(), jpgs(3)).andExpect(status().isOk()));
        long middleId = uploaded.get(1).get("imageId").asLong();
        deleteImage(myToken, myReview.getId(), middleId).andExpect(status().isOk());
        upload(myToken, myReview.getId(), jpgs(1)).andExpect(status().isOk());
        JsonNode expected = data(upload(myToken, myReview.getId(), jpgs(1)).andExpect(status().isOk())); // 1·3·4·5번

        // 상품 리뷰 목록 (비회원, 기본 최신순): 나중에 만든 남의 리뷰(사진 없음)가 먼저
        JsonNode productReviews = data(mockMvc.perform(get("/api/products/{productId}/reviews", product.getId()))
                .andExpect(status().isOk())).get("content");
        assertThat(productReviews.get(0).get("reviewId").asLong()).isEqualTo(otherReview.getId());
        assertThat(productReviews.get(0).get("imageUrls").isArray()).isTrue();
        assertThat(productReviews.get(0).get("imageUrls")).isEmpty();
        assertThat(productReviews.get(0).get("images")).isEmpty();
        assertImages(productReviews.get(1), expected);

        // 내 리뷰 목록
        JsonNode myReviews = data(mockMvc.perform(get("/api/reviews/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken)).andExpect(status().isOk())).get("content");
        assertThat(myReviews).hasSize(1);
        assertImages(myReviews.get(0), expected);

        // 리뷰 수정 응답 (본문 PATCH는 그대로, 사진은 유지)
        JsonNode updated = data(mockMvc.perform(patch("/api/reviews/{reviewId}", myReview.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("rating", 3, "content", "고쳤어요"))))
                .andExpect(status().isOk()));
        assertThat(updated.get("content").asText()).isEqualTo("고쳤어요");
        assertImages(updated, expected);
    }

    @Test
    @DisplayName("17. N+1 없음: 리뷰 20건 × 사진 5장이어도 내 리뷰 목록 SQL 4번(목록·개수·절감액·사진), 상품 리뷰 목록 5번(+상품 확인)")
    void noNPlusOne() {
        List<Review> reviews = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            reviews.add(reviewRepository.save(Review.create(me, product, 2000L + i, 5, "리뷰" + i)));
        }
        List<ReviewImage> images = new ArrayList<>();
        for (Review review : reviews) {
            for (int order = 1; order <= 5; order++) {
                images.add(ReviewImage.create(review, "/uploads/reviews/" + review.getId() + "/" + order + ".jpg", order));
            }
        }
        reviewImageRepository.saveAll(images);
        Statistics statistics = statistics();
        statistics.setStatisticsEnabled(true);

        statistics.clear();
        PageResponse<MyReviewResponse> mine = reviewService.getMyReviews(me.getId(), 0, 10);
        assertThat(mine.content()).hasSize(10).allSatisfy(review -> assertThat(review.imageUrls()).hasSize(5));
        assertThat(statistics.getEntityFetchCount()).as("LAZY 리뷰·상품을 따로 불러온 횟수").isZero();
        assertThat(statistics.getPrepareStatementCount()).as("내 리뷰 목록 SQL 수").isEqualTo(4);

        statistics.clear();
        PageResponse<ReviewResponse> productPage = reviewService.getReviews(product.getId(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id")));
        assertThat(productPage.content()).hasSize(10).allSatisfy(review -> assertThat(review.images()).hasSize(5));
        assertThat(statistics.getEntityFetchCount()).as("LAZY 리뷰·회원을 따로 불러온 횟수").isZero();
        // 상품 확인 1 + 목록 1 + 개수 1 + 절감액 1 + 사진 1
        assertThat(statistics.getPrepareStatementCount()).as("상품 리뷰 목록 SQL 수").isEqualTo(5);
    }

    @Test
    @DisplayName("19. 기존 응답 필드는 그대로이고 imageUrls·images만 추가 (ReviewResponse 11개, MyReviewResponse 12개)")
    void existingFieldsKept() throws Exception {
        upload(myToken, myReview.getId(), jpgs(1)).andExpect(status().isOk());

        JsonNode productReview = data(mockMvc.perform(get("/api/products/{productId}/reviews", product.getId()))
                .andExpect(status().isOk())).get("content").get(0);
        assertThat(fieldNames(productReview)).containsExactlyInAnyOrder("reviewId", "productId", "memberId", "nickname",
                "rating", "content", "createdAt", "updatedAt", "savingAmount", "imageUrls", "images");

        JsonNode myReview = data(mockMvc.perform(get("/api/reviews/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken)).andExpect(status().isOk())).get("content").get(0);
        assertThat(fieldNames(myReview)).containsExactlyInAnyOrder("reviewId", "orderItemId", "productId", "productName",
                "thumbnailUrl", "rating", "content", "createdAt", "updatedAt", "savingAmount", "imageUrls", "images");
        assertThat(fieldNames(myReview.get("images").get(0))).containsExactly("imageId", "imageUrl", "sortOrder");
    }

    // ---- 파일 ----

    static byte[] jpg(int size) {
        return withHeader(size, (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0);
    }

    static byte[] png(int size) {
        return withHeader(size, (byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G', (byte) '\r', (byte) '\n', (byte) 0x1A,
                (byte) '\n');
    }

    static byte[] webp(int size) {
        byte[] header = "RIFF0000WEBPVP8 ".getBytes(StandardCharsets.US_ASCII);
        return withHeader(size, header);
    }

    private static byte[] withHeader(int size, byte... header) {
        byte[] bytes = new byte[Math.max(size, header.length)];
        System.arraycopy(header, 0, bytes, 0, header.length);
        for (int i = header.length; i < bytes.length; i++) {
            bytes[i] = (byte) i;
        }
        return bytes;
    }

    static MockMultipartFile file(String filename, String contentType, byte[] bytes) {
        return new MockMultipartFile("files", filename, contentType, bytes);
    }

    private static MockMultipartFile[] jpgs(int count) {
        MockMultipartFile[] files = new MockMultipartFile[count];
        for (int i = 0; i < count; i++) {
            files[i] = file("photo" + i + ".jpg", "image/jpeg", jpg(50 + i));
        }
        return files;
    }

    private static List<MultipartFile> multipartJpgs(int count) {
        return List.of(jpgs(count));
    }

    /** 3번에서 6장 한 번에 올리기용: 사진이 없는 남의 리뷰가 아니라, 사진 없는 새 내 리뷰 */
    private Long otherReviewSafeId() {
        return reviewRepository.save(Review.create(me, product, 1003L, 3, "사진 없는 리뷰")).getId();
    }

    private static Path stored(String url) {
        return Path.of(UPLOAD_DIR, url.substring("/uploads/".length()));
    }

    private static List<Path> storedFiles(Long reviewId) throws IOException {
        Path dir = Path.of(UPLOAD_DIR, "reviews", String.valueOf(reviewId));
        if (!Files.exists(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.toList();
        }
    }

    private void assertNothingSaved(Long reviewId) throws IOException {
        assertThat(reviewImageRepository.countByReviewId(reviewId)).isZero();
        assertThat(storedFiles(reviewId)).isEmpty();
    }

    private static void assertImages(JsonNode review, JsonNode expected) {
        assertThat(review.get("images")).hasSize(expected.size());
        for (int i = 0; i < expected.size(); i++) {
            assertThat(review.get("images").get(i).get("imageId").asLong())
                    .isEqualTo(expected.get(i).get("imageId").asLong());
            assertThat(review.get("images").get(i).get("sortOrder").asInt())
                    .isEqualTo(expected.get(i).get("sortOrder").asInt());
            assertThat(review.get("imageUrls").get(i).asText()).isEqualTo(expected.get(i).get("imageUrl").asText());
        }
        assertThat(review.get("imageUrls")).hasSize(expected.size());
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
            names.add(it.next());
        }
        return names;
    }

    private Statistics statistics() {
        return entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    }

    private static ListAppender<ILoggingEvent> captureLogs() {
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        ((Logger) LoggerFactory.getLogger(ReviewImageService.class)).addAppender(appender);
        return appender;
    }

    // ---- 요청 ----

    private ResultActions upload(String token, Long reviewId, MockMultipartFile... files) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart("/api/reviews/{reviewId}/images", reviewId);
        for (MockMultipartFile file : files) {
            request.file(file);
        }
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private ResultActions deleteImage(String token, Long reviewId, Long imageId) throws Exception {
        var request = delete("/api/reviews/{reviewId}/images/{imageId}", reviewId, imageId);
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
