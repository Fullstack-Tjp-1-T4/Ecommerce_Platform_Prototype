package com.shop.domain.member.controller;

import com.shop.domain.member.dto.MemberResponse;
import com.shop.domain.member.service.MemberService;
import com.shop.global.response.ApiResponse;
import com.shop.global.response.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin - Member", description = "관리자 회원 관리")
@RestController
@RequestMapping("/api/admin/members")
@RequiredArgsConstructor
public class AdminMemberController {

    /** 한 페이지 최대 개수. 더 크게 요청하면 50개로 줄인다. */
    static final int MAX_PAGE_SIZE = 50;

    private final MemberService memberService;

    @Operation(summary = "회원 목록",
            description = "ADMIN만 호출할 수 있습니다. 최신 가입순입니다. "
                    + "예: <code>?page=0&size=20&keyword=test&includeDeleted=false</code><br>"
                    + "탈퇴 회원은 기본으로 빠지고, includeDeleted=true면 deleted=true로 함께 나옵니다. "
                    + "비밀번호는 응답에 없습니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 page가 0보다 작거나 size가 1보다 작음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자가 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping
    public ApiResponse<PageResponse<MemberResponse>> getMembers(
            @Parameter(description = "페이지 번호 (0부터)") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(description = "페이지 크기 (기본 20, 최대 50)") @RequestParam(defaultValue = "20") @Min(1) int size,
            @Parameter(description = "이메일·닉네임 부분 일치 검색 (대소문자 무시)") @RequestParam(required = false) String keyword,
            @Parameter(description = "탈퇴 회원 포함 여부") @RequestParam(defaultValue = "false") boolean includeDeleted) {
        PageRequest pageable = PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE), Sort.by(Sort.Direction.DESC, "id"));
        return ApiResponse.success(memberService.getMembers(keyword, includeDeleted, pageable));
    }
}
