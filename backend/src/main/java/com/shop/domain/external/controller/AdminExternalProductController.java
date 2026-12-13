package com.shop.domain.external.controller;

import com.shop.domain.external.autoimport.AutoImportedProductResponse;
import com.shop.domain.external.autoimport.ExternalAutoImportService;
import com.shop.domain.external.refresh.ExternalProductRefreshService;
import com.shop.domain.external.refresh.GoneExternalProductResponse;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.dto.ExternalProductImportRequest;
import com.shop.domain.external.dto.ExternalProductImportResponse;
import com.shop.domain.external.dto.ExternalProductSearchResult;
import com.shop.domain.external.service.ExternalProductImportService;
import com.shop.domain.external.service.ExternalProductService;
import com.shop.global.response.ApiResponse;
import com.shop.global.response.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin - External Product",
        description = "외부 상품 API(기본 Discogs) 미리보기·가져오기 (관리자 전용). 미리보기는 저장하지 않고, 가져오기만 상품으로 등록합니다. "
                + "이미지·가격은 Discogs Restricted Data라 상품으로 저장하거나 고객 화면에 노출하지 않음. 저장 대상은 CC0 필드(이름·형식·국가·연도·레이블)와 externalId·sourceUrl만. "
                + "Discogs 데이터를 보여 줄 때는 출처(\"Data provided by Discogs.\" + sourceUrl 링크)를 함께 표시합니다. "
                + "(docs/external-product-guide.md)")
@RestController
@RequestMapping("/api/admin/external-products")
@RequiredArgsConstructor
public class AdminExternalProductController {

    private final ExternalProductService externalProductService;
    private final ExternalProductImportService externalProductImportService;
    private final ExternalAutoImportService externalAutoImportService;
    private final ExternalProductRefreshService externalProductRefreshService;

    @Operation(summary = "외부 상품 검색 (미리보기)",
            description = "실물 음반(Vinyl·CD·Cassette)만 돌려줍니다. 디지털(File)이 포함됐거나 이미지가 없는 항목은 빠지므로 "
                    + "content 수가 size보다 적을 수 있습니다(excludedCount).<br>"
                    + "imported·productId로 이미 가져온 상품인지 표시합니다.<br>"
                    + "목록에는 가격이 없습니다. 참고 가격(USD)은 단건 상세에서 확인하세요.<br>"
                    + "이미지·가격은 Discogs Restricted Data라 상품으로 저장하거나 고객 화면에 노출하지 않음. 저장 대상은 CC0 필드(이름·형식·국가·연도·레이블)와 externalId·sourceUrl만.<br>"
                    + "외부 API 한도는 분당 60회입니다(서버 전체 공유).")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 검색어 없음·100자 초과 / 페이지 범위(0~199) / 형식이 Vinyl·CD·Cassette가 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "429",
                    description = "EXTERNAL_002 외부 API 요청 한도 초과 (1분 뒤 다시 시도)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502",
                    description = "EXTERNAL_003 외부 API 오류·응답 시간 초과 (연결 3초, 읽기 5초)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503",
                    description = "EXTERNAL_004 외부 API 설정 오류 (토큰 없음·잘못된 토큰·지원하지 않는 소스)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping
    public ApiResponse<ExternalProductSearchResult> search(
            @Parameter(description = "검색어 (1~100자)", example = "radiohead") @RequestParam String keyword,
            @Parameter(description = "페이지 (0부터, 최대 199)", example = "0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "형식: Vinyl(기본) · CD · Cassette", example = "Vinyl")
            @RequestParam(required = false) String format) {
        return ApiResponse.success(externalProductService.search(keyword, format, page));
    }

    @Operation(summary = "외부 상품 상세 (미리보기)",
            description = "참고 가격 referencePriceUsd(USD, Discogs 마켓 최저가)와 매물 수를 포함합니다. "
                    + "원화 판매가가 아니며, 실제 판매가는 공동구매를 열 때 관리자가 원화로 입력합니다.<br>"
                    + "같은 상품은 10분 동안 캐시한 값을 돌려줍니다.<br>"
                    + "이미지·가격은 Discogs Restricted Data라 상품으로 저장하거나 고객 화면에 노출하지 않음. 저장 대상은 CC0 필드(이름·형식·국가·연도·레이블)와 externalId·sourceUrl만.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 externalId가 숫자가 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "EXTERNAL_001 없는 상품, 또는 디지털·지원하지 않는 형식·이미지 없음으로 미리보기 대상이 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "429",
                    description = "EXTERNAL_002 외부 API 요청 한도 초과",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502",
                    description = "EXTERNAL_003 외부 API 오류·응답 시간 초과",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503",
                    description = "EXTERNAL_004 외부 API 설정 오류",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/{externalId}")
    public ApiResponse<ExternalProductDetail> getDetail(
            @Parameter(description = "외부 상품 ID (Discogs release ID)", example = "104277")
            @PathVariable String externalId) {
        return ApiResponse.success(externalProductService.getDetail(externalId));
    }

    @Operation(summary = "외부 상품 가져오기 (우리 상품으로 등록)",
            description = "서버가 외부 상품 상세를 다시 읽어 상품을 등록합니다. 상품명·형식 등은 요청으로 받지 않습니다.<br>"
                    + "저장: name(\"아티스트 - 앨범\"), description(비우면 \"형식 / 레이블 / 연도\"), "
                    + "externalSource·externalId·externalUrl(출처 링크).<br>"
                    + "이미지·가격은 Discogs Restricted Data라 저장하지 않습니다. 등록 뒤 "
                    + "POST /api/admin/products/{productId}/images로 직접 찍은 사진을 올리세요.<br>"
                    + "응답 originCountry는 공동구매 등록(POST /api/admin/group-buys)의 원산지로 쓰면 됩니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "등록 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 카테고리 없음(null)·설명 5000자 초과·externalId가 숫자가 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "CATEGORY_001 카테고리 없음 / EXTERNAL_001 외부 상품 없음·가져오기 대상 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "EXTERNAL_005 이미 가져온 외부 상품 (data.productId에 기존 상품 ID)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "429",
                    description = "EXTERNAL_002 외부 API 요청 한도 초과",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502",
                    description = "EXTERNAL_003 외부 API 오류·응답 시간 초과",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503",
                    description = "EXTERNAL_004 외부 API 설정 오류",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping("/{externalId}/import")
    public ResponseEntity<ApiResponse<ExternalProductImportResponse>> importProduct(
            @Parameter(description = "외부 상품 ID (Discogs release ID)", example = "104277")
            @PathVariable String externalId,
            @Valid @RequestBody ExternalProductImportRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(externalProductImportService.importProduct(externalId, request)));
    }

    @Operation(summary = "자동 가져온 상품 목록",
            description = "스케줄러(EXTERNAL_AUTO_IMPORT_ENABLED=true)가 자동으로 가져온 상품을 최근 것부터 돌려줍니다. "
                    + "공동구매는 자동으로 열리지 않으므로, 공동구매 등록 대상을 고를 때 씁니다.<br>"
                    + "thumbnailUrl은 서버가 직접 그린 커버 이미지입니다 (Discogs 이미지 아님). 외부 API는 부르지 않습니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/auto-imports")
    public ApiResponse<PageResponse<AutoImportedProductResponse>> getAutoImportedProducts(
            @Parameter(description = "페이지 (0부터)", example = "0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "페이지 크기 (1~100)", example = "20") @RequestParam(defaultValue = "20") int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100),
                Sort.by(Sort.Direction.DESC, "id"));
        return ApiResponse.success(externalAutoImportService.getAutoImportedProducts(pageable));
    }

    @Operation(summary = "외부에서 없어져 판매 중단한 상품 목록",
            description = "갱신 스케줄러(EXTERNAL_PRODUCT_REFRESH_ENABLED=true)가 외부 API에서 실제 404를 2번 연속 받아 "
                    + "판매 중단(discontinued=true)한 상품을 최근 것부터 돌려줍니다.<br>"
                    + "공동구매는 자동으로 바꾸지 않습니다. openGroupBuyCount가 0보다 크면 관리자가 처리해야 합니다.<br>"
                    + "외부 API는 부르지 않습니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/gone")
    public ApiResponse<PageResponse<GoneExternalProductResponse>> getGoneProducts(
            @Parameter(description = "페이지 (0부터)", example = "0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "페이지 크기 (1~100)", example = "20") @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(externalProductRefreshService.getGoneProducts(
                PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100))));
    }
}
