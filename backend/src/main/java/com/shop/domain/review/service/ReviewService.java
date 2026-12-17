package com.shop.domain.review.service;

import com.shop.domain.member.entity.Member;
import com.shop.domain.member.service.MemberService;
import com.shop.domain.order.service.OrderService;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.service.ProductService;
import com.shop.domain.review.dto.MyReviewResponse;
import com.shop.domain.review.dto.ReviewCreateRequest;
import com.shop.domain.review.dto.ReviewImageResponse;
import com.shop.domain.review.dto.ReviewResponse;
import com.shop.domain.review.dto.ReviewUpdateRequest;
import com.shop.domain.review.entity.Review;
import com.shop.domain.review.exception.ReviewErrorCode;
import com.shop.domain.review.repository.ReviewRepository;
import com.shop.global.exception.CustomException;
import com.shop.global.response.PageResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReviewService {

    /** 내 리뷰 목록 기본 개수 */
    public static final int MY_REVIEW_DEFAULT_SIZE = 10;
    /** 내 리뷰 목록 최대 개수 (넘으면 100으로 맞춤) */
    public static final int MY_REVIEW_MAX_SIZE = 100;

    private final ReviewRepository reviewRepository;
    private final MemberService memberService;
    private final ProductService productService;
    private final OrderService orderService;
    private final ReviewImageService reviewImageService;

    /** 리뷰 등록 (구매 확정된 본인 주문 상품, 주문 상품당 1개). 반환값은 reviewId */
    @Transactional
    public Long createReview(Long memberId, ReviewCreateRequest request) {
        Member member = memberService.findMember(memberId);
        Product product = productService.findProduct(request.productId());
        validatePurchaseConfirmed(memberId, request.productId(), request.orderItemId());
        if (reviewRepository.existsByOrderItemId(request.orderItemId())) {
            throw new CustomException(ReviewErrorCode.DUPLICATE_REVIEW);
        }

        Review review = reviewRepository.save(
                Review.create(member, product, request.orderItemId(), request.rating(), request.content()));
        refreshProductRating(product);
        return review.getId();
    }

    /** 상품별 리뷰 목록 */
    public PageResponse<ReviewResponse> getReviews(Long productId, Pageable pageable) {
        productService.findProduct(productId);
        Page<Review> reviews = reviewRepository.findAllByProductIdWithMember(productId, pageable);
        Map<Long, Integer> savings = savingAmounts(reviews);
        Map<Long, List<ReviewImageResponse>> images = images(reviews);
        return PageResponse.from(reviews.map(review -> ReviewResponse.from(review, savings.get(review.getOrderItemId()),
                images.getOrDefault(review.getId(), List.of()))));
    }

    /**
     * 내 리뷰 목록. 최신순(id 내림차순) 고정, 클라이언트 정렬은 받지 않는다.
     * page가 음수면 0, size가 1보다 작으면 기본값 10, 100보다 크면 100으로 맞춘다.
     */
    public PageResponse<MyReviewResponse> getMyReviews(Long memberId, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), myReviewPageSize(size), Sort.by(Sort.Direction.DESC, "id"));
        Page<Review> reviews = reviewRepository.findAllByMemberIdWithProduct(memberId, pageable);
        Map<Long, Integer> savings = savingAmounts(reviews);
        Map<Long, List<ReviewImageResponse>> images = images(reviews);
        return PageResponse.from(reviews.map(review -> MyReviewResponse.from(review, savings.get(review.getOrderItemId()),
                images.getOrDefault(review.getId(), List.of()))));
    }

    static int myReviewPageSize(int size) {
        if (size < 1) {
            return MY_REVIEW_DEFAULT_SIZE;
        }
        return Math.min(size, MY_REVIEW_MAX_SIZE);
    }

    /** 리뷰 수정 (본인만) */
    @Transactional
    public ReviewResponse updateReview(Long memberId, Long reviewId, ReviewUpdateRequest request) {
        Review review = findOwnedReview(memberId, reviewId);
        review.update(request.rating(), request.content());
        refreshProductRating(review.getProduct());
        return ReviewResponse.from(review, orderService.getSavingAmounts(List.of(review.getOrderItemId()))
                .get(review.getOrderItemId()), reviewImageService.getImages(List.of(review.getId()))
                .getOrDefault(review.getId(), List.of()));
    }

    /** 리뷰 삭제 (본인만). 리뷰 사진 행을 먼저 지우고, 실제 사진 파일은 커밋 뒤에 지운다 */
    @Transactional
    public void deleteReview(Long memberId, Long reviewId) {
        Review review = findOwnedReview(memberId, reviewId);
        Product product = review.getProduct();
        reviewImageService.deleteAllOfReview(review.getId());
        reviewRepository.delete(review);
        refreshProductRating(product);
    }

    /**
     * 구매 확정된 본인 주문 상품인지 확인한다 (백엔드C OrderService.isPurchaseConfirmed).
     * 주문 상품이 없음 · 본인 주문 아님 · 다른 상품 · 취소됨 · 구매 확정(CONFIRMED) 전이면 모두 REVIEW_003.
     * 이유를 나누지 않아 남의 주문 상품이 있는지 응답으로 드러나지 않는다.
     */
    private void validatePurchaseConfirmed(Long memberId, Long productId, Long orderItemId) {
        if (!orderService.isPurchaseConfirmed(memberId, productId, orderItemId)) {
            throw new CustomException(ReviewErrorCode.NOT_PURCHASE_CONFIRMED);
        }
    }

    private Review findOwnedReview(Long memberId, Long reviewId) {
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new CustomException(ReviewErrorCode.REVIEW_NOT_FOUND));
        if (!review.isWrittenBy(memberId)) {
            throw new CustomException(ReviewErrorCode.NOT_REVIEW_WRITER);
        }
        return review;
    }

    /** 리뷰 한 페이지의 배송비 절감액을 주문 상품 ID로 한 번에 구한다 (리뷰마다 주문 상품을 조회하지 않게) */
    private Map<Long, Integer> savingAmounts(Page<Review> reviews) {
        return orderService.getSavingAmounts(reviews.map(Review::getOrderItemId).toSet());
    }

    /** 리뷰 한 페이지의 사진을 리뷰 ID로 한 번에 구한다 (리뷰마다 사진을 조회하지 않게) */
    private Map<Long, List<ReviewImageResponse>> images(Page<Review> reviews) {
        return reviewImageService.getImages(reviews.map(Review::getId).toSet());
    }

    /** 상품의 평균 평점·리뷰 수를 리뷰 테이블에서 다시 계산해 반영한다. (조회 전 변경 내용은 자동 flush됨) */
    private void refreshProductRating(Product product) {
        double average = reviewRepository.findAverageRatingByProductId(product.getId());
        int count = (int) reviewRepository.countByProductId(product.getId());
        product.updateRating(BigDecimal.valueOf(average).setScale(1, RoundingMode.HALF_UP), count);
    }
}
