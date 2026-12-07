package com.shop.domain.review.controller;

import com.shop.domain.review.dto.ReviewResponse;
import com.shop.domain.review.service.ReviewService;
import com.shop.global.response.ApiResponse;
import com.shop.global.response.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 상품별 리뷰 목록. GET /api/products/** 는 비회원 공개 URL이라 여기에 둔다. (/api/reviews/** 는 USER 전용) */
@Tag(name = "Review", description = "리뷰 작성·수정·삭제 (로그인 필요)")
@RestController
@RequestMapping("/api/products/{productId}/reviews")
@RequiredArgsConstructor
public class ProductReviewController {

    private final ReviewService reviewService;

    @Operation(summary = "상품 리뷰 목록 (비회원 가능)", description = "최신순. page는 0부터 시작합니다.")
    @GetMapping
    public ApiResponse<PageResponse<ReviewResponse>> getReviews(
            @PathVariable Long productId,
            @ParameterObject @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return ApiResponse.success(reviewService.getReviews(productId, pageable));
    }
}
