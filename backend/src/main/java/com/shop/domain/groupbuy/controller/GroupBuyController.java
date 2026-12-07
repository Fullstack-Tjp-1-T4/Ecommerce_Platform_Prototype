package com.shop.domain.groupbuy.controller;

import com.shop.domain.groupbuy.dto.GroupBuyDetailResponse;
import com.shop.domain.groupbuy.dto.GroupBuyListResponse;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.service.GroupBuyService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "GroupBuy", description = "공동구매 조회 (비회원 가능)")
@RestController
@RequestMapping("/api/group-buys")
@RequiredArgsConstructor
public class GroupBuyController {

    private final GroupBuyService groupBuyService;

    @Operation(summary = "공동구매 목록", description = "status(OPEN/SUCCESS/FAILED), productId는 선택. page는 0부터 시작합니다.")
    @GetMapping
    public ApiResponse<PageResponse<GroupBuyListResponse>> getGroupBuys(
            @RequestParam(required = false) GroupBuyStatus status,
            @RequestParam(required = false) Long productId,
            @ParameterObject @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return ApiResponse.success(groupBuyService.getGroupBuys(status, productId, pageable));
    }

    @Operation(summary = "공동구매 상세")
    @GetMapping("/{groupBuyId}")
    public ApiResponse<GroupBuyDetailResponse> getGroupBuy(@PathVariable Long groupBuyId) {
        return ApiResponse.success(groupBuyService.getGroupBuy(groupBuyId));
    }
}
