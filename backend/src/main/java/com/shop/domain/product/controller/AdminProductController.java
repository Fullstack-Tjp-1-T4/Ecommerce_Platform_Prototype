package com.shop.domain.product.controller;

import com.shop.domain.product.dto.ProductCreateRequest;
import com.shop.domain.product.dto.ProductDetailResponse;
import com.shop.domain.product.dto.ProductImageReorderRequest;
import com.shop.domain.product.dto.ProductImageResponse;
import com.shop.domain.product.dto.ProductUpdateRequest;
import com.shop.domain.product.service.ProductImageService;
import com.shop.domain.product.service.ProductService;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Admin - Product", description = "관리자 상품 관리")
@RestController
@RequestMapping("/api/admin/products")
@RequiredArgsConstructor
public class AdminProductController {

    private final ProductService productService;
    private final ProductImageService productImageService;

    @Operation(summary = "상품 등록",
            description = "응답 data는 생성된 productId입니다. 단종 여부는 false로 시작합니다.<br>"
                    + "상품 상태 itemCondition: NEW(신상) / USED(중고). 단종은 등록 후 수정 API의 discontinued로 바꿉니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "등록 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 (message에 \"필드: 이유\")",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "CATEGORY_001 존재하지 않는 카테고리",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping
    public ResponseEntity<ApiResponse<Long>> createProduct(@Valid @RequestBody ProductCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(productService.createProduct(request)));
    }

    @Operation(summary = "상품 수정",
            description = "바꿀 값만 보냅니다. null이거나 빠진 값은 바뀌지 않습니다.<br>"
                    + "description·thumbnailUrl은 빈 문자열(\"\")을 보내면 값을 지웁니다.<br>"
                    + "discontinued: true면 단종 처리, false면 판매 재개. 평점·리뷰 수는 바꿀 수 없습니다.<br>"
                    + "응답 data는 수정된 상품 상세입니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "수정 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "PRODUCT_001 상품 없음 / CATEGORY_001 존재하지 않는 카테고리",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PatchMapping("/{productId}")
    public ApiResponse<ProductDetailResponse> updateProduct(@PathVariable Long productId,
                                                            @Valid @RequestBody ProductUpdateRequest request) {
        return ApiResponse.success(productService.updateProduct(productId, request));
    }

    @Operation(summary = "상품 이미지 업로드",
            description = "multipart/form-data의 files에 이미지 1~10개를 담아 보냅니다.<br>"
                    + "형식: jpg·jpeg·png·webp (확장자·Content-Type·파일 내용이 모두 맞아야 함), 파일당 5MB 이하.<br>"
                    + "기존 이미지 뒤에 순서대로 붙고, 상품에 썸네일이 없으면 첫 이미지가 썸네일이 됩니다.<br>"
                    + "하나라도 잘못되면 아무것도 저장하지 않습니다. 응답 data는 이번에 추가된 이미지 목록입니다.<br>"
                    + "imageUrl은 /uploads/... 상대 경로라 API 주소를 앞에 붙여 씁니다 (http로 시작하면 그대로).")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "업로드 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "PRODUCT_002 지원하지 않는 이미지 형식 / PRODUCT_003 이미지 크기 초과 / "
                            + "COMMON_001 파일 없음·10개 초과·빈 파일·5MB·전체 55MB 초과(\"이미지는 장당 5MB, 한 번에 10장까지 올릴 수 있어요.\")",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "PRODUCT_001 상품 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping(value = "/{productId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<List<ProductImageResponse>>> uploadImages(
            @PathVariable Long productId,
            @RequestPart(value = "files", required = false) List<MultipartFile> files) {
        // files가 없을 때 공통 500 대신 COMMON_001을 주려고 required = false로 받고 서비스에서 검사한다
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(productImageService.uploadImages(productId, files)));
    }

    @Operation(summary = "상품 이미지 삭제",
            description = "상품 이미지 한 장을 지웁니다. DB 기록과 업로드 폴더의 실제 파일을 같이 지웁니다.<br>"
                    + "imageId는 상품 상세(GET /api/products/{productId})의 images[].imageId로 확인합니다.<br>"
                    + "지운 이미지가 썸네일이면 남은 이미지 중 첫 번째(sortOrder가 가장 작은 것)가 썸네일이 되고, "
                    + "남은 이미지가 없으면 썸네일은 비워집니다(null).<br>"
                    + "남은 이미지의 sortOrder는 바뀌지 않습니다. 모두 지운 뒤 다시 올리면 sortOrder는 1부터 붙고 첫 장이 썸네일이 됩니다.<br>"
                    + "실제 파일 삭제가 실패해도 이미지 기록은 지워집니다 (서버 경고 로그만 남음).<br>"
                    + "응답 data는 남은 이미지 목록(sortOrder 순)입니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "삭제 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_005 로그인 필요",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "PRODUCT_001 상품 없음 / PRODUCT_004 이미지 없음(없는 imageId이거나 다른 상품의 이미지)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @DeleteMapping("/{productId}/images/{imageId}")
    public ApiResponse<List<ProductImageResponse>> deleteImage(@PathVariable Long productId,
                                                               @PathVariable Long imageId) {
        return ApiResponse.success(productImageService.deleteImage(productId, imageId));
    }

    @Operation(summary = "상품 이미지 순서 변경",
            description = "이 상품의 사진 imageId <b>전체</b>를 원하는 순서대로 보냅니다. 예: {\"imageIds\": [15, 12, 13]}<br>"
                    + "imageId는 상품 상세(GET /api/products/{productId})의 images[].imageId로 확인합니다.<br>"
                    + "sortOrder는 보낸 순서대로 1부터 다시 매겨집니다 (삭제로 비었던 번호도 정리됨).<br>"
                    + "썸네일이 비어 있거나 이 상품의 사진 중 하나였으면 새 첫 사진이 썸네일이 되어 "
                    + "상품 목록·공동구매 목록의 썸네일도 바뀝니다. "
                    + "수정 API로 넣은 외부 주소가 썸네일이면 그대로 둡니다.<br>"
                    + "두 관리자가 동시에 바꾸면 차례대로 처리되고 나중 요청의 순서가 남습니다. "
                    + "그 사이 사진이 추가·삭제됐으면 409 PRODUCT_006 또는 404 PRODUCT_004이므로 새로 고친 뒤 다시 보내 주세요.<br>"
                    + "응답 data는 새 순서의 이미지 목록입니다 (삭제 API 응답과 같은 모양).")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "순서 변경 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 imageIds 없음·빈 목록·null 포함 / PRODUCT_005 같은 imageId 중복",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_005 로그인 필요",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "PRODUCT_001 상품 없음 / PRODUCT_004 이미지 없음(없는 imageId이거나 다른 상품의 이미지)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "PRODUCT_006 빠진 사진이 있음 (그 사이 사진이 추가됨: 새로 고친 뒤 다시 시도)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PutMapping("/{productId}/images/order")
    public ApiResponse<List<ProductImageResponse>> reorderImages(@PathVariable Long productId,
                                                                 @Valid @RequestBody ProductImageReorderRequest request) {
        return ApiResponse.success(productImageService.reorderImages(productId, request.imageIds()));
    }
}
