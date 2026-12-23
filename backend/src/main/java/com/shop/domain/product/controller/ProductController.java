package com.shop.domain.product.controller;

import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.product.dto.OriginCountryResponse;
import com.shop.domain.product.dto.ProductDetailResponse;
import com.shop.domain.product.dto.ProductListResponse;
import com.shop.domain.product.dto.ProductSearchCondition;
import com.shop.domain.product.dto.ProductSortType;
import com.shop.domain.product.dto.ShippingRegion;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.service.ProductService;
import com.shop.global.response.ApiResponse;
import com.shop.global.response.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Product", description = "상품 조회 (비회원 가능)")
@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @Operation(summary = "상품 목록",
            description = "검색·필터 조건은 모두 선택이며, 빼면 적용하지 않습니다. page는 0부터, 기본 size는 12입니다.<br>"
                    + "정렬은 sortBy로만 정합니다 (LATEST 최신순 / ACHIEVEMENT_RATE 모집률순 / DEADLINE 마감 임박순 / "
                    + "REMAINING 남은 수량 적은 순 / RATING 평점순, 기본 LATEST).<br>"
                    + "마감 임박순·남은 수량순에서 끝난 공동구매(마감 지남, 남은 수량순은 품절 포함)는 진행 중인 것 뒤로, "
                    + "공동구매 없는 상품은 맨 뒤로 갑니다.<br>"
                    + "원산지 필터 예: 일본 공동구매만 → ?country=일본<br>"
                    + "배송지 필터 예: 제주·도서산간 배송 가능만 → ?shippingRegion=REMOTE (DOMESTIC이거나 빼면 전체)<br>"
                    + "상품 상태 필터는 itemCondition과 discontinued를 함께 씁니다. "
                    + "예: 중고 단종 상품 → ?itemCondition=USED&discontinued=true<br>"
                    + "groupBuy는 상품의 가장 최근 공동구매 1건이며, 공동구매가 없으면 null입니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "CATEGORY_001: 존재하지 않는 카테고리",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    // 정렬은 sortBy로만 받으므로 Pageable의 sort는 문서에서 숨기고 page, size만 보여 준다
    @Parameters({
            @Parameter(name = "page", in = ParameterIn.QUERY, description = "페이지 번호 (0부터)",
                    schema = @Schema(type = "integer", defaultValue = "0", minimum = "0")),
            @Parameter(name = "size", in = ParameterIn.QUERY, description = "한 페이지 개수",
                    schema = @Schema(type = "integer", defaultValue = "12", minimum = "1"))
    })
    @GetMapping
    public ApiResponse<PageResponse<ProductListResponse>> getProducts(
            @Parameter(description = "상품명 검색어 (대소문자 무시)") @RequestParam(required = false) String keyword,
            @Parameter(description = "카테고리 ID (없는 ID면 404 CATEGORY_001)") @RequestParam(required = false) Long categoryId,
            @Parameter(description = "원산지(대표 공동구매의 구매 국가). 값이 같은 것만 (부분 일치 안 함, 앞뒤 공백·대소문자 무시). 비우면 전체",
                    example = "일본") @RequestParam(required = false) String country,
            @Parameter(description = "상품 상태: NEW(신상) / USED(중고). 비우면 전체") @RequestParam(required = false) ItemCondition itemCondition,
            @Parameter(description = "단종 여부: true면 단종만, false면 판매 중만. 비우면 전체") @RequestParam(required = false) Boolean discontinued,
            @Parameter(description = "대표 공동구매 상태. OPEN은 마감 시각이 아직 지나지 않은 것만") @RequestParam(required = false) GroupBuyStatus groupBuyStatus,
            @Parameter(description = "정렬 기준 (기본 LATEST)") @RequestParam(required = false) ProductSortType sortBy,
            @Parameter(description = "배송지: DOMESTIC = 전체(조건 없음) / REMOTE = 대표 공동구매가 제주·도서산간 배송 가능인 상품만 "
                    + "(공동구매 없는 상품은 빠짐). 비우면 전체, 그 밖의 값은 400 COMMON_001")
            @RequestParam(required = false) ShippingRegion shippingRegion,
            @Parameter(hidden = true) @PageableDefault(size = 12) Pageable pageable) {
        ProductSearchCondition condition = new ProductSearchCondition(
                keyword, categoryId, country, itemCondition, discontinued, groupBuyStatus, sortBy, shippingRegion);
        return ApiResponse.success(productService.getProducts(condition, pageable));
    }

    @Operation(summary = "원산지 목록",
            description = "상품 목록 원산지 필터에 쓸 원산지와 상품 수를 줍니다. 로그인 없이 부를 수 있고 페이지는 없습니다.<br>"
                    + "상품 수는 상품의 가장 최근 공동구매 원산지 기준이며 공동구매 상태(모집 중·성공·실패)는 따지지 않습니다. "
                    + "GET /api/products?country={name}의 totalElements와 같습니다.<br>"
                    + "앞뒤 공백·대소문자만 다른 값은 하나로 합치고(가장 많이 쓰인 표기로 보여 줌), "
                    + "가운데 띄어쓰기가 다른 값은 따로 나옵니다. 공동구매가 없는 상품, 상품이 없는 원산지는 나오지 않습니다.<br>"
                    + "정렬은 이름 가나다순입니다 (영문이 한글보다 앞).")
    @SecurityRequirements
    @GetMapping("/origin-countries")
    public ApiResponse<List<OriginCountryResponse>> getOriginCountries() {
        return ApiResponse.success(productService.getOriginCountries());
    }

    @Operation(summary = "상품 상세")
    @GetMapping("/{productId}")
    public ApiResponse<ProductDetailResponse> getProduct(@PathVariable Long productId) {
        return ApiResponse.success(productService.getProduct(productId));
    }
}
