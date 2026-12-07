package com.shop.domain.review.service;

import com.shop.domain.member.entity.Member;
import com.shop.domain.member.service.MemberService;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.service.ProductService;
import com.shop.domain.review.dto.ReviewCreateRequest;
import com.shop.domain.review.dto.ReviewResponse;
import com.shop.domain.review.dto.ReviewUpdateRequest;
import com.shop.domain.review.entity.Review;
import com.shop.domain.review.exception.ReviewErrorCode;
import com.shop.domain.review.repository.ReviewRepository;
import com.shop.global.exception.CustomException;
import com.shop.global.response.PageResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final MemberService memberService;
    private final ProductService productService;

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
        return PageResponse.from(
                reviewRepository.findAllByProductIdWithMember(productId, pageable).map(ReviewResponse::from));
    }

    /** 리뷰 수정 (본인만) */
    @Transactional
    public ReviewResponse updateReview(Long memberId, Long reviewId, ReviewUpdateRequest request) {
        Review review = findOwnedReview(memberId, reviewId);
        review.update(request.rating(), request.content());
        refreshProductRating(review.getProduct());
        return ReviewResponse.from(review);
    }

    /** 리뷰 삭제 (본인만) */
    @Transactional
    public void deleteReview(Long memberId, Long reviewId) {
        Review review = findOwnedReview(memberId, reviewId);
        Product product = review.getProduct();
        reviewRepository.delete(review);
        refreshProductRating(product);
    }

    /**
     * 구매 확정된 본인 주문 상품인지 확인한다.
     * TODO: 주문(백엔드C)이 생기면 아래를 확인하고, 아니면 ReviewErrorCode.NOT_PURCHASE_CONFIRMED를 던질 것.
     *  - 주문 상품이 memberId 본인 주문에 속하는지
     *  - 주문 상품의 상품이 productId와 같은지
     *  - 구매 확정 상태인지
     * 지금은 개발 중 리뷰 기능을 시험할 수 있도록 통과시킨다.
     */
    private void validatePurchaseConfirmed(Long memberId, Long productId, Long orderItemId) {
        log.warn("[TODO] 구매 확정 확인 없이 리뷰 작성 허용: memberId={}, productId={}, orderItemId={}",
                memberId, productId, orderItemId);
    }

    private Review findOwnedReview(Long memberId, Long reviewId) {
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new CustomException(ReviewErrorCode.REVIEW_NOT_FOUND));
        if (!review.isWrittenBy(memberId)) {
            throw new CustomException(ReviewErrorCode.NOT_REVIEW_WRITER);
        }
        return review;
    }

    /** 상품의 평균 평점·리뷰 수를 리뷰 테이블에서 다시 계산해 반영한다. (조회 전 변경 내용은 자동 flush됨) */
    private void refreshProductRating(Product product) {
        double average = reviewRepository.findAverageRatingByProductId(product.getId());
        int count = (int) reviewRepository.countByProductId(product.getId());
        product.updateRating(BigDecimal.valueOf(average).setScale(1, RoundingMode.HALF_UP), count);
    }
}
