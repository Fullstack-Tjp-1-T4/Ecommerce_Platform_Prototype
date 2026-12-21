package com.shop.domain.review.controller;

import com.shop.domain.review.dto.MyReviewResponse;
import com.shop.domain.review.dto.ReviewCreateRequest;
import com.shop.domain.review.dto.ReviewImageResponse;
import com.shop.domain.review.dto.ReviewResponse;
import com.shop.domain.review.dto.ReviewUpdateRequest;
import com.shop.domain.review.service.ReviewImageService;
import com.shop.domain.review.service.ReviewService;
import com.shop.global.response.ApiResponse;
import com.shop.global.response.PageResponse;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 리뷰 작성·수정·삭제와 내 리뷰 목록 (USER만).
 * 상품별 목록 조회는 ProductReviewController(GET /api/products/{productId}/reviews)
 */
@Tag(name = "Review", description = "리뷰 작성·수정·삭제 (로그인 필요)")
@RestController
@RequestMapping("/api/reviews")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;
    private final ReviewImageService reviewImageService;

    @Operation(summary = "리뷰 등록", description = "구매 확정된 본인 주문 상품만, 주문 상품당 1개. 응답 data는 reviewId입니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "등록 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 / REVIEW_003 구매 확정된 본인 주문 상품이 아님 "
                            + "(주문 상품 없음 · 본인 주문 아님 · 다른 상품 · 취소됨 · 구매 확정 전)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 USER만 작성 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "PRODUCT_001 상품 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "REVIEW_002 이미 리뷰를 작성한 주문 상품",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping
    public ResponseEntity<ApiResponse<Long>> createReview(@AuthenticationPrincipal Long memberId,
                                                          @Valid @RequestBody ReviewCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(reviewService.createReview(memberId, request)));
    }

    @Operation(summary = "내 리뷰 목록 (마이페이지)",
            description = "로그인한 회원이 쓴 리뷰를 최신순(reviewId 내림차순)으로 줍니다. 정렬은 고정이라 sort는 받지 않습니다.\n\n"
                    + "- page: 0부터 시작, 음수면 0\n"
                    + "- size: 기본 10, 최대 100 (100보다 크면 100, 1보다 작으면 10으로 맞춤)\n"
                    + "- 목록은 data.content에 있습니다. orderItemId로 마이페이지 참여 내역(주문 상품)과 연결하세요.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 USER만 조회 가능 (관리자 불가)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/me")
    public ApiResponse<PageResponse<MyReviewResponse>> getMyReviews(
            @AuthenticationPrincipal Long memberId,
            @Parameter(description = "페이지 번호 (0부터)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "한 페이지 개수 (기본 10, 최대 100)") @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(reviewService.getMyReviews(memberId, page, size));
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

    @Operation(summary = "리뷰 사진 업로드 (본인 리뷰)",
            description = "리뷰를 먼저 등록(POST /api/reviews)해 받은 reviewId에 사진을 붙입니다.<br>"
                    + "multipart/form-data의 files에 사진을 담아 보냅니다. 리뷰당 최대 5장(이미 있는 사진 + 이번 사진).<br>"
                    + "형식: jpg·jpeg·png·webp (확장자·Content-Type·파일 내용이 모두 맞아야 함), 장당 5MB 이하.<br>"
                    + "기존 사진 뒤에 순서대로 붙고, 하나라도 잘못되면 아무것도 저장하지 않습니다.<br>"
                    + "응답 data는 그 리뷰의 사진 전체 목록(sortOrder 순)입니다.<br>"
                    + "imageUrl은 /uploads/... 상대 경로라 API 주소를 앞에 붙여 씁니다 (http로 시작하면 그대로).<br>"
                    + "사진 교체는 삭제(DELETE …/images/{imageId}) 후 다시 올리기로 합니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "업로드 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "PRODUCT_002 지원하지 않는 이미지 형식 / PRODUCT_003 이미지 크기 초과(5MB) / "
                            + "COMMON_001 파일 없음·빈 파일·리뷰당 5장 초과",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_005 로그인 필요",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "REVIEW_004 본인 리뷰가 아님 / AUTH_004 USER만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "REVIEW_001 리뷰 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping(value = "/{reviewId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<List<ReviewImageResponse>> uploadImages(
            @AuthenticationPrincipal Long memberId,
            @PathVariable Long reviewId,
            @RequestPart(value = "files", required = false) List<MultipartFile> files) {
        // files가 없을 때 공통 500 대신 COMMON_001을 주려고 required = false로 받고 서비스에서 검사한다
        return ApiResponse.success(reviewImageService.uploadImages(memberId, reviewId, files));
    }

    @Operation(summary = "리뷰 사진 삭제 (본인 리뷰)",
            description = "리뷰 사진 한 장을 지웁니다. DB 기록과 업로드 폴더의 실제 파일을 같이 지웁니다.<br>"
                    + "imageId는 리뷰 응답의 images[].imageId로 확인합니다.<br>"
                    + "남은 사진의 sortOrder는 바뀌지 않습니다. 실제 파일 삭제가 실패해도 사진 기록은 지워집니다 (서버 경고 로그만 남음).<br>"
                    + "응답 data는 남은 사진 목록(sortOrder 순)입니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "삭제 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_005 로그인 필요",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "REVIEW_004 본인 리뷰가 아님 / AUTH_004 USER만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "REVIEW_001 리뷰 없음 / REVIEW_005 사진 없음(없는 imageId이거나 다른 리뷰의 사진)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @DeleteMapping("/{reviewId}/images/{imageId}")
    public ApiResponse<List<ReviewImageResponse>> deleteImage(@AuthenticationPrincipal Long memberId,
                                                              @PathVariable Long reviewId,
                                                              @PathVariable Long imageId) {
        return ApiResponse.success(reviewImageService.deleteImage(memberId, reviewId, imageId));
    }
}
