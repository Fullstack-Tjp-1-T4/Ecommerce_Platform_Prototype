package com.shop.domain.member.controller;

import com.shop.domain.member.dto.MemberResponse;
import com.shop.domain.member.service.MemberService;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin - Member", description = "관리자 회원 관리")
@RestController
@RequestMapping("/api/admin/members")
@RequiredArgsConstructor
public class AdminMemberController {

    private final MemberService memberService;

    @Operation(summary = "회원 목록", description = "page는 0부터 시작합니다. 예: ?page=0&size=20")
    @GetMapping
    public ApiResponse<PageResponse<MemberResponse>> getMembers(
            @ParameterObject @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return ApiResponse.success(memberService.getMembers(pageable));
    }
}
