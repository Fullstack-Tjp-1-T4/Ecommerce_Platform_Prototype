package com.shop.domain.review.controller;

import com.shop.domain.review.dto.ReviewImageResponse;
import com.shop.domain.review.service.AdminReviewService;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin - Review", description = "관리자 리뷰 관리")
@RestController
@RequestMapping("/api/admin/reviews")
@RequiredArgsConstructor
public class AdminReviewController {

    private final AdminReviewService adminReviewService;

    @Operation(summary = "리뷰 사진 삭제 (관리자)",
            description = "부적절한 사진 등을 관리자가 지웁니다. 리뷰 글(별점·내용)은 그대로 두고 사진 한 장만 지웁니다.<br>"
                    + "본인 삭제(DELETE /api/reviews/{reviewId}/images/{imageId})와 처리는 같고, 작성자 확인만 하지 않습니다. "
                    + "응답 data는 남은 사진 목록(순서대로)이며, 남은 사진의 sortOrder는 바뀌지 않습니다.<br>"
                    + "실제 파일은 DB 삭제가 확정된 뒤 지웁니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "삭제 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_005 로그인 필요",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "REVIEW_001 리뷰 없음 / REVIEW_005 사진 없음(다른 리뷰의 사진 포함)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @DeleteMapping("/{reviewId}/images/{imageId}")
    public ApiResponse<List<ReviewImageResponse>> deleteReviewImage(
            @Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable Long reviewId,
            @PathVariable Long imageId) {
        return ApiResponse.success(adminReviewService.deleteReviewImage(adminId, reviewId, imageId));
    }
}
