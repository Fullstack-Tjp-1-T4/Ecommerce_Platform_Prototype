package com.shop.domain.member.controller;

import com.shop.domain.member.dto.MemberResponse;
import com.shop.domain.member.dto.MemberUpdateRequest;
import com.shop.domain.member.dto.PasswordChangeRequest;
import com.shop.domain.member.service.MemberService;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Member", description = "내 정보")
@RestController
@RequestMapping("/api/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @Operation(summary = "내 정보 조회")
    @GetMapping("/me")
    public ApiResponse<MemberResponse> getMyInfo(@AuthenticationPrincipal Long memberId) {
        return ApiResponse.success(memberService.getMyInfo(memberId));
    }

    @Operation(summary = "내 정보 수정", description = "nickname, phone 중 바꿀 값만 보냅니다.")
    @PatchMapping("/me")
    public ApiResponse<MemberResponse> updateMyInfo(@AuthenticationPrincipal Long memberId,
                                                    @Valid @RequestBody MemberUpdateRequest request) {
        return ApiResponse.success(memberService.updateMyInfo(memberId, request));
    }

    @Operation(summary = "비밀번호 변경",
            description = "현재 비밀번호가 맞아야 바뀝니다. 바꾸면 Refresh Token이 지워져서 다른 기기는 다시 로그인해야 합니다.")
    @PatchMapping("/me/password")
    public ApiResponse<Void> changePassword(@AuthenticationPrincipal Long memberId,
                                            @Valid @RequestBody PasswordChangeRequest request) {
        memberService.changePassword(memberId, request);
        return ApiResponse.success();
    }
}
