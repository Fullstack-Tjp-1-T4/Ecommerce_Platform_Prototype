package com.shop.domain.member.controller;

import com.shop.domain.member.dto.FindAccountRequest;
import com.shop.domain.member.dto.FindAccountResponse;
import com.shop.domain.member.dto.LoginRequest;
import com.shop.domain.member.dto.ReissueRequest;
import com.shop.domain.member.dto.SignupRequest;
import com.shop.domain.member.dto.SocialLoginRequest;
import com.shop.domain.member.dto.SignupResponse;
import com.shop.domain.member.dto.TokenResponse;
import com.shop.domain.member.oauth.SocialAuthService;
import com.shop.domain.member.service.AuthService;
import com.shop.domain.member.service.FindAccountService;
import com.shop.global.jwt.JwtProvider;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Swagger 문서: 에러 응답은 모두 ApiResponse 형식이고, 어떤 code가 오는지 description에 적는다.
 * 토큰 없이 부르는 API에는 {@code @SecurityRequirements}(빈 값)를 붙여 자물쇠 표시를 뺀다.
 */
@Tag(name = "Auth", description = "회원가입·로그인·토큰")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final SocialAuthService socialAuthService;
    private final FindAccountService findAccountService;

    @Operation(summary = "회원가입", description = "성공 시 201과 memberId를 반환합니다. 비밀번호는 영문·숫자 포함 8~20자입니다.")
    @SecurityRequirements
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "가입 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 (message에 \"필드: 이유\")",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "MEMBER_001 이미 가입된 이메일 / MEMBER_003 이미 사용 중인 닉네임",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping("/signup")
    public ResponseEntity<ApiResponse<SignupResponse>> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(authService.signup(request)));
    }

    @Operation(summary = "로그인", description = "Access Token(15분)과 Refresh Token(로그인 상태 유지 안 함 30분 / rememberMe=true 7일)을 발급합니다.")
    @SecurityRequirements
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "로그인 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_001 이메일 또는 비밀번호 불일치 (없는 이메일·탈퇴 회원도 같은 코드)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "429",
                    description = "AUTH_006 같은 이메일·IP로 5번 연속 실패 → 10분 차단 (맞는 비밀번호여도 차단)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        // 운영은 forward-headers-strategy=native라 getRemoteAddr()가 실제 접속 IP (LoginAttemptService 참고)
        return ApiResponse.success(authService.login(request, httpRequest.getRemoteAddr()));
    }

    @Operation(summary = "소셜 로그인 (구글·카카오)",
            description = "구글·카카오 인가 코드로 로그인합니다. 처음 온 계정이면 가입까지 하고, 일반 로그인과 같은 토큰을 줍니다. "
                    + "provider는 google, kakao를 지원합니다. 카카오 이메일을 받지 못하면 kakao_{회원번호}@kakao.local로 가입합니다.")
    @SecurityRequirements
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "로그인(또는 가입) 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 / AUTH_009 이메일 미인증 구글 계정 / "
                            + "AUTH_010 허용되지 않은 redirectUri / AUTH_012 인가 코드 만료·재사용",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "AUTH_008 같은 이메일로 가입된 계정이 있음 (자동 연결하지 않음)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502",
                    description = "AUTH_011 구글·카카오 서버 오류·응답 시간 초과",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503",
                    description = "AUTH_007 서버에 해당 소셜 로그인 설정이 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping("/social/{provider}")
    public ApiResponse<TokenResponse> socialLogin(@PathVariable String provider,
                                                  @Valid @RequestBody SocialLoginRequest request) {
        return ApiResponse.success(socialAuthService.login(provider, request));
    }

    @Operation(summary = "계정 찾기 (가입 방법 조회)",
            description = "이메일로 가입한 계정의 가입 방법(LOCAL·GOOGLE·KAKAO)만 알려 줍니다. 이름·닉네임 등 다른 정보는 주지 않습니다. "
                    + "같은 IP에서 첫 요청부터 10분 동안 10번까지 (막힌 요청은 세지 않음).")
    @SecurityRequirements
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "가입된 계정 있음"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 (이메일 형식)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "MEMBER_002 가입된 계정 없음 (탈퇴 회원·카카오 임시 이메일도 같은 응답)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "429",
                    description = "AUTH_013 요청이 너무 많음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping("/find-account")
    public ApiResponse<FindAccountResponse> findAccount(@Valid @RequestBody FindAccountRequest request,
                                                        HttpServletRequest httpRequest) {
        return ApiResponse.success(findAccountService.findAccount(request.email(), httpRequest.getRemoteAddr()));
    }

    @Operation(summary = "토큰 재발급",
            description = "Refresh Token으로 두 토큰을 모두 새로 발급합니다. 사용한 Refresh Token은 다시 쓸 수 없습니다.")
    @SecurityRequirements
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "재발급 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 Refresh Token 만료 (다시 로그인) / "
                            + "AUTH_003 유효하지 않음 (이미 사용·로그아웃·변조·탈퇴 회원)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping("/reissue")
    public ApiResponse<TokenResponse> reissue(@Valid @RequestBody ReissueRequest request) {
        return ApiResponse.success(authService.reissue(request.refreshToken()));
    }

    @Operation(summary = "로그아웃", description = "Refresh Token을 삭제하고 현재 Access Token을 사용 중지합니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "로그아웃 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 만료 / AUTH_003 유효하지 않은 토큰 / AUTH_005 토큰 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping("/logout")
    public ApiResponse<Void> logout(@AuthenticationPrincipal Long memberId, HttpServletRequest request) {
        authService.logout(memberId, JwtProvider.resolveToken(request));
        return ApiResponse.success();
    }
}
