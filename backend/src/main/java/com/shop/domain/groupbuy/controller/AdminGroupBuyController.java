package com.shop.domain.groupbuy.controller;

import com.shop.domain.groupbuy.dto.GroupBuyCreateRequest;
import com.shop.domain.groupbuy.service.GroupBuyService;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin - GroupBuy", description = "관리자 공동구매 관리")
@RestController
@RequestMapping("/api/admin/group-buys")
@RequiredArgsConstructor
public class AdminGroupBuyController {

    private final GroupBuyService groupBuyService;

    @Operation(summary = "공동구매 등록", description = "응답 data는 생성된 groupBuyId입니다.")
    @PostMapping
    public ResponseEntity<ApiResponse<Long>> createGroupBuy(@Valid @RequestBody GroupBuyCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(groupBuyService.createGroupBuy(request)));
    }
}
