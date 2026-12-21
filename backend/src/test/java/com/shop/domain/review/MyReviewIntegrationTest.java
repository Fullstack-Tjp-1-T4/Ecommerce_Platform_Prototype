package com.shop.domain.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.review.dto.MyReviewResponse;
import com.shop.domain.review.entity.Review;
import com.shop.domain.review.repository.ReviewRepository;
import com.shop.domain.review.service.ReviewService;
import com.shop.global.response.PageResponse;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 내 리뷰 목록 GET /api/reviews/me 통합 테스트.
 * 리뷰는 구매 확정 확인을 거치지 않고 저장소로 바로 넣는다 (구매 확정 확인은 ReviewPurchaseIntegrationTest에서 확인).
 * order_item_id는 연관관계 없는 Long 컬럼이라 테스트용 번호(1001~)를 쓴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MyReviewIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final String URL = "/api/reviews/me";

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
    ReviewService reviewService;

    @Autowired
    EntityManagerFactory entityManagerFactory;

    Member me;
    Member other;
    Category category;
    String myToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        me = memberRepository.save(Member.createUser("me@test.com", passwordEncoder.encode(PASSWORD),
                "나", "내닉네임", "010-1111-1111"));
        other = memberRepository.save(Member.createUser("other@test.com", passwordEncoder.encode(PASSWORD),
                "다른사람", "다른닉", "010-2222-2222"));
        myToken = login("me@test.com");
        category = categoryRepository.save(Category.create("피규어"));
    }

    @AfterEach
    void tearDown() {
        statistics().setStatisticsEnabled(false);
        cleanUp();
    }

    @Test
    @DisplayName("1. 내 리뷰만 최신순(reviewId 내림차순)으로 나오고 다른 회원 리뷰는 빠진다")
    void onlyMineNewestFirst() throws Exception {
        Product product = product("건담", null);
        Review first = review(me, product, 1001L, 5, "첫 리뷰");
        review(other, product, 1002L, 1, "남의 리뷰");
        Review second = review(me, product, 1003L, 4, "두 번째 리뷰");

        getMyReviews(myToken, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.content[0].reviewId").value(second.getId()))
                .andExpect(jsonPath("$.data.content[1].reviewId").value(first.getId()))
                .andExpect(jsonPath("$.data.totalElements").value(2));
    }

    @Test
    @DisplayName("2. 응답 필드: 리뷰(reviewId·orderItemId·rating·content·createdAt·updatedAt)와 상품(productId·productName·thumbnailUrl)")
    void fields() throws Exception {
        Product product = product("레트로 휴대용 게임기", "/uploads/products/game.jpg");
        Review review = review(me, product, 1001L, 4, "화면이 선명해요.");

        String body = getMyReviews(myToken, "")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode item = objectMapper.readTree(body).at("/data/content/0");

        assertThat(item.get("reviewId").asLong()).isEqualTo(review.getId());
        assertThat(item.get("orderItemId").asLong()).isEqualTo(1001L);
        assertThat(item.get("productId").asLong()).isEqualTo(product.getId());
        assertThat(item.get("productName").asText()).isEqualTo("레트로 휴대용 게임기");
        assertThat(item.get("thumbnailUrl").asText()).isEqualTo("/uploads/products/game.jpg");
        assertThat(item.get("rating").asInt()).isEqualTo(4);
        assertThat(item.get("content").asText()).isEqualTo("화면이 선명해요.");
        assertThat(item.get("createdAt").asText()).isNotBlank();
        assertThat(item.get("updatedAt").asText()).isNotBlank();
        // 본인 목록이라 작성자 정보는 넣지 않는다
        assertThat(item.has("memberId")).isFalse();
        assertThat(item.has("nickname")).isFalse();
        // 테스트용 주문 상품 번호(1001)는 실제 주문 상품이 없어 절감액은 null
        assertThat(item.has("savingAmount")).isTrue();
        assertThat(item.get("savingAmount").isNull()).isTrue();
        // 리뷰 사진(imageUrls·images)이 추가되어 12개. 사진이 없으면 빈 배열
        assertThat(item.get("imageUrls").isArray()).isTrue();
        assertThat(item.get("imageUrls")).isEmpty();
        assertThat(item.get("images")).isEmpty();
        assertThat(item.size()).isEqualTo(12);
    }

    @Test
    @DisplayName("3. 페이지 나누기: 리뷰 3개를 size=2로 부르면 2개·hasNext=true, 다음 페이지 1개·hasNext=false")
    void paging() throws Exception {
        Product product = product("건담", null);
        Review oldest = review(me, product, 1001L, 5, "1");
        Review middle = review(me, product, 1002L, 4, "2");
        Review newest = review(me, product, 1003L, 3, "3");

        getMyReviews(myToken, "?page=0&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.content[0].reviewId").value(newest.getId()))
                .andExpect(jsonPath("$.data.content[1].reviewId").value(middle.getId()))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.hasNext").value(true));

        getMyReviews(myToken, "?page=1&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].reviewId").value(oldest.getId()))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @Test
    @DisplayName("4. 리뷰가 없으면 빈 content, totalElements=0")
    void empty() throws Exception {
        review(other, product("건담", null), 1001L, 5, "남의 리뷰");

        getMyReviews(myToken, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(0))
                .andExpect(jsonPath("$.data.totalElements").value(0))
                .andExpect(jsonPath("$.data.totalPages").value(0))
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @Test
    @DisplayName("5. 수정한 리뷰는 바뀐 평점·내용과 새 updatedAt으로 나온다")
    void updatedReview() throws Exception {
        Review review = review(me, product("건담", null), 1001L, 5, "처음 내용");
        LocalDateTime past = LocalDateTime.of(2026, 1, 1, 10, 0);
        jdbcTemplate.update("update review set created_at = ?, updated_at = ? where review_id = ?",
                Timestamp.valueOf(past), Timestamp.valueOf(past), review.getId());

        mockMvc.perform(patch("/api/reviews/" + review.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 2, "content", "고친 내용"))))
                .andExpect(status().isOk());

        String body = getMyReviews(myToken, "")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode item = objectMapper.readTree(body).at("/data/content/0");
        assertThat(item.get("rating").asInt()).isEqualTo(2);
        assertThat(item.get("content").asText()).isEqualTo("고친 내용");
        assertThat(LocalDateTime.parse(item.get("createdAt").asText())).isEqualTo(past);
        assertThat(LocalDateTime.parse(item.get("updatedAt").asText())).isAfter(past);
    }

    @Test
    @DisplayName("6. 삭제한 리뷰는 목록에서 빠진다")
    void deletedReview() throws Exception {
        Product product = product("건담", null);
        Review kept = review(me, product, 1001L, 5, "남길 리뷰");
        Review removed = review(me, product, 1002L, 3, "지울 리뷰");

        mockMvc.perform(delete("/api/reviews/" + removed.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + myToken))
                .andExpect(status().isOk());

        getMyReviews(myToken, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].reviewId").value(kept.getId()))
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    @DisplayName("7. 상품 썸네일이 없으면 thumbnailUrl은 null")
    void noThumbnail() throws Exception {
        review(me, product("썸네일 없는 상품", null), 1001L, 5, "좋아요");

        getMyReviews(myToken, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].productName").value("썸네일 없는 상품"))
                .andExpect(jsonPath("$.data.content[0].thumbnailUrl").value(nullValue()));
    }

    @Test
    @DisplayName("8. 로그인하지 않으면 401 AUTH_005")
    void unauthenticated() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
    }

    @Test
    @DisplayName("9. 관리자 토큰이면 403 AUTH_004 (/api/reviews/** 는 USER 전용)")
    void adminForbidden() throws Exception {
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));

        getMyReviews(login("admin@test.com"), "")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
    }

    @Test
    @DisplayName("10. sort를 보내도(없는 필드·오름차순) 무시하고 최신순, 500 없음")
    void sortParameterIgnored() throws Exception {
        Product product = product("건담", null);
        Review first = review(me, product, 1001L, 5, "1");
        Review second = review(me, product, 1002L, 4, "2");

        for (String query : new String[] {"?sort=noSuchField", "?sort=id,asc", "?sort=rating,desc"}) {
            getMyReviews(myToken, query)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content[0].reviewId").value(second.getId()))
                    .andExpect(jsonPath("$.data.content[1].reviewId").value(first.getId()));
        }
    }

    @Test
    @DisplayName("11. N+1 없음: 서로 다른 상품 리뷰 3개를 조회해도 SQL은 목록 1번 + 개수 1번 + 주문 상품(절감액) 1번 + 리뷰 사진 1번, 상품 추가 조회 0번")
    void noNPlusOne() {
        for (int i = 1; i <= 3; i++) {
            review(me, product("상품" + i, "/uploads/products/" + i + ".jpg"), 1000L + i, 5, "리뷰" + i);
        }
        Statistics statistics = statistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        // size=2라 다음 페이지가 있어 개수 쿼리도 나간다 (목록 1 + 개수 1 + 절감액용 주문 상품 일괄 조회 1 + 리뷰 사진 일괄 조회 1)
        PageResponse<MyReviewResponse> page = reviewService.getMyReviews(me.getId(), 0, 2);

        assertThat(page.content()).extracting(MyReviewResponse::productName).containsExactly("상품3", "상품2");
        assertThat(page.totalElements()).isEqualTo(3);
        assertThat(statistics.getEntityFetchCount()).as("LAZY 상품을 따로 불러온 횟수").isZero();
        assertThat(statistics.getPrepareStatementCount()).as("실행한 SQL 수").isEqualTo(4);
    }

    @Test
    @DisplayName("13. (추가) size: 기본 10, 100보다 크면 100, 1보다 작으면 10, page 음수면 0")
    void pageSizeLimit() throws Exception {
        review(me, product("건담", null), 1001L, 5, "좋아요");

        getMyReviews(myToken, "").andExpect(jsonPath("$.data.size").value(10));
        getMyReviews(myToken, "?size=100").andExpect(jsonPath("$.data.size").value(100));
        getMyReviews(myToken, "?size=101").andExpect(jsonPath("$.data.size").value(100));
        getMyReviews(myToken, "?size=5000").andExpect(jsonPath("$.data.size").value(100));
        getMyReviews(myToken, "?size=0").andExpect(jsonPath("$.data.size").value(10));
        getMyReviews(myToken, "?size=-3").andExpect(jsonPath("$.data.size").value(10));
        getMyReviews(myToken, "?page=-1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.content.length()").value(1));
    }

    private ResultActions getMyReviews(String token, String query) throws Exception {
        return mockMvc.perform(get(URL + query).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private Product product(String name, String thumbnailUrl) {
        return productRepository.save(Product.create(category, name, "설명", thumbnailUrl, ItemCondition.NEW));
    }

    private Review review(Member member, Product product, Long orderItemId, int rating, String content) {
        return reviewRepository.save(Review.create(member, product, orderItemId, rating, content));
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

    /** FK 순서대로 지운다 (다른 통합 테스트가 남긴 주문·리뷰도 함께) */
    private void cleanUp() {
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
    }
}
