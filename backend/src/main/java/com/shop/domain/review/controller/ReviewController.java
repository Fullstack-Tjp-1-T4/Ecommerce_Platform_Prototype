package com.shop.domain.review.controller;

import com.shop.domain.review.dto.ReviewCreateRequest;
import com.shop.domain.review.dto.ReviewResponse;
import com.shop.domain.review.dto.ReviewUpdateRequest;
import com.shop.domain.review.service.ReviewService;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 리뷰 작성·수정·삭제 (USER만). 목록 조회는 ProductReviewController(GET /api/products/{productId}/reviews) */
@Tag(name = "Review", description = "리뷰 작성·수정·삭제 (로그인 필요)")
@RestController
@RequestMapping("/api/reviews")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;

    @Operation(summary = "리뷰 등록", description = "구매 확정된 본인 주문 상품만, 주문 상품당 1개. 응답 data는 reviewId입니다.")
    @PostMapping
    public ResponseEntity<ApiResponse<Long>> createReview(@AuthenticationPrincipal Long memberId,
                                                          @Valid @RequestBody ReviewCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(reviewService.createReview(memberId, request)));
    }

    @Operation(summary = "리뷰 수정")
    @PatchMapping("/{reviewId}")
    public ApiResponse<ReviewResponse> updateReview(@AuthenticationPrincipal Long memberId,
                                                    @PathVariable Long reviewId,
                                                    @Valid @RequestBody ReviewUpdateRequest request) {
        return ApiResponse.success(reviewService.updateReview(memberId, reviewId, request));
    }

    @Operation(summary = "리뷰 삭제")
    @DeleteMapping("/{reviewId}")
    public ApiResponse<Void> deleteReview(@AuthenticationPrincipal Long memberId, @PathVariable Long reviewId) {
        reviewService.deleteReview(memberId, reviewId);
        return ApiResponse.success();
    }
}
