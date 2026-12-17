package com.shop.domain.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.shop.domain.category.entity.Category;
import com.shop.domain.member.entity.Member;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.review.entity.Review;
import com.shop.domain.review.repository.ReviewImageRepository;
import com.shop.domain.review.repository.ReviewRepository;
import com.shop.domain.review.service.ReviewImageService;
import com.shop.global.file.FileStorageService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

/** 13. 리뷰 사진 저장 뒤 실패하면 이번에 저장한 파일을 지운다 (고아 파일 방지) */
class ReviewImageServiceTest {

    private static final long MEMBER_ID = 7L;
    private static final long REVIEW_ID = 1L;

    ReviewRepository reviewRepository = mock(ReviewRepository.class);
    ReviewImageRepository reviewImageRepository = mock(ReviewImageRepository.class);
    FileStorageService fileStorageService = mock(FileStorageService.class);
    ReviewImageService reviewImageService =
            new ReviewImageService(reviewRepository, reviewImageRepository, fileStorageService);

    List<MultipartFile> files = List.of(
            new MockMultipartFile("files", "a.jpg", "image/jpeg", ReviewImageIntegrationTest.jpg(10)),
            new MockMultipartFile("files", "b.png", "image/png", ReviewImageIntegrationTest.png(10)));

    @BeforeEach
    void setUp() {
        Member member = Member.createUser("me@test.com", "pw", "나", "닉", "010-1111-1111");
        ReflectionTestUtils.setField(member, "id", MEMBER_ID);
        Product product = Product.create(Category.create("피규어"), "피규어", null, null, ItemCondition.NEW);
        Review review = Review.create(member, product, 1001L, 5, "좋아요");
        given(reviewRepository.findByIdForUpdate(REVIEW_ID)).willReturn(Optional.of(review));
        given(reviewImageRepository.countByReviewId(anyLong())).willReturn(0L);
        given(reviewImageRepository.findMaxSortOrder(anyLong())).willReturn(0);
    }

    @Test
    @DisplayName("13-1. DB 저장이 실패하면 저장했던 파일을 모두 지우고 예외를 그대로 던진다")
    void deleteFilesWhenDbFails() {
        given(fileStorageService.store(any(), eq("reviews/1"), eq("jpg"))).willReturn("/uploads/reviews/1/a.jpg");
        given(fileStorageService.store(any(), eq("reviews/1"), eq("png"))).willReturn("/uploads/reviews/1/b.png");
        given(reviewImageRepository.saveAllAndFlush(anyList())).willThrow(new DataIntegrityViolationException("db"));

        assertThatThrownBy(() -> reviewImageService.uploadImages(MEMBER_ID, REVIEW_ID, files))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(fileStorageService).delete("/uploads/reviews/1/a.jpg");
        verify(fileStorageService).delete("/uploads/reviews/1/b.png");
    }

    @Test
    @DisplayName("13-2. 두 번째 파일 저장이 실패하면 첫 번째 파일을 지우고 DB에는 저장하지 않는다")
    void deleteFilesWhenStoreFails() {
        given(fileStorageService.store(any(), eq("reviews/1"), eq("jpg"))).willReturn("/uploads/reviews/1/a.jpg");
        given(fileStorageService.store(any(), eq("reviews/1"), eq("png")))
                .willThrow(new UncheckedIOException(new IOException("disk full")));

        assertThatThrownBy(() -> reviewImageService.uploadImages(MEMBER_ID, REVIEW_ID, files))
                .isInstanceOf(UncheckedIOException.class);

        verify(fileStorageService).delete("/uploads/reviews/1/a.jpg");
        verify(reviewImageRepository, never()).saveAllAndFlush(anyList());
    }

    @Test
    @DisplayName("13-3. 파일 정리까지 실패해도 원래 예외를 던지고, 정리 실패는 suppressed로 남긴다")
    void cleanupFailureIsSuppressed() {
        given(fileStorageService.store(any(), any(), any())).willReturn("/uploads/reviews/1/x.jpg");
        given(reviewImageRepository.saveAllAndFlush(anyList())).willThrow(new DataIntegrityViolationException("db"));
        doThrow(new IllegalStateException("cleanup")).when(fileStorageService).delete(any());

        assertThatThrownBy(() -> reviewImageService.uploadImages(MEMBER_ID, REVIEW_ID, files))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(e -> assertThat(e.getSuppressed()).hasSize(2));
    }
}
