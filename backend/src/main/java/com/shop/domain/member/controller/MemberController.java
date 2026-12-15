package com.shop.domain.member.controller;

import com.shop.domain.member.dto.MemberResponse;
import com.shop.domain.member.dto.MemberUpdateRequest;
import com.shop.domain.member.dto.PasswordChangeRequest;
import com.shop.domain.member.dto.WithdrawRequest;
import com.shop.domain.member.service.MemberService;
import com.shop.global.jwt.JwtProvider;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 모든 API가 로그인 필요: 토큰 오류는 401 AUTH_002(만료) / AUTH_003(유효하지 않음) / AUTH_005(토큰 없음) */
@Tag(name = "Member", description = "내 정보")
@RestController
@RequestMapping("/api/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @Operation(summary = "내 정보 조회")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "MEMBER_002 회원 없음 (탈퇴 회원 포함)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/me")
    public ApiResponse<MemberResponse> getMyInfo(@AuthenticationPrincipal Long memberId) {
        return ApiResponse.success(memberService.getMyInfo(memberId));
    }

    @Operation(summary = "내 정보 수정",
            description = "nickname, phone 중 바꿀 값만 보냅니다. email·role·password는 보내도 바뀌지 않습니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "수정 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 (닉네임 길이, 전화번호 형식)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "MEMBER_003 이미 사용 중인 닉네임",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PatchMapping("/me")
    public ApiResponse<MemberResponse> updateMyInfo(@AuthenticationPrincipal Long memberId,
                                                    @Valid @RequestBody MemberUpdateRequest request) {
        return ApiResponse.success(memberService.updateMyInfo(memberId, request));
    }

    @Operation(summary = "비밀번호 변경",
            description = "현재 비밀번호가 맞아야 바뀝니다. 새 비밀번호는 영문·숫자 포함 8~20자입니다. "
                    + "바꾸면 Refresh Token이 지워져서 다른 기기는 다시 로그인해야 합니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "변경 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "MEMBER_004 현재 비밀번호 불일치 / COMMON_001 새 비밀번호 규칙 위반",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PatchMapping("/me/password")
    public ApiResponse<Void> changePassword(@AuthenticationPrincipal Long memberId,
                                            @Valid @RequestBody PasswordChangeRequest request) {
        memberService.changePassword(memberId, request);
        return ApiResponse.success();
    }

    @Operation(summary = "회원 탈퇴",
            description = "현재 비밀번호가 맞아야 탈퇴합니다. 탈퇴하면 이메일·닉네임 등 개인정보가 지워지고, "
                    + "Refresh Token 삭제 + 지금 Access Token 사용 중지(로그아웃과 같음)가 함께 처리됩니다. "
                    + "같은 이메일·닉네임으로 다시 가입할 수 있습니다. 관리자 계정은 탈퇴할 수 없습니다.<br>"
                    + "<b>프론트:</b> DELETE인데 body가 있으므로 axios는 "
                    + "<code>axios.delete(url, { data: { password } })</code>로 보내야 합니다. "
                    + "(<code>axios.delete(url, { password })</code>로 보내면 body가 비어서 400)")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "탈퇴 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "MEMBER_004 비밀번호 불일치 / MEMBER_005 관리자 계정은 탈퇴 불가 / "
                            + "COMMON_001 비밀번호 미입력",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 (이미 탈퇴·로그아웃한 토큰 포함) / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @DeleteMapping("/me")
    public ApiResponse<Void> withdraw(@AuthenticationPrincipal Long memberId,
                                      @Valid @RequestBody(required = false) WithdrawRequest request,
                                      HttpServletRequest httpRequest) {
        memberService.withdraw(memberId, request, JwtProvider.resolveToken(httpRequest));
        return ApiResponse.success();
    }
}
