package com.shop.domain.member.controller;

import com.shop.domain.member.dto.LoginRequest;
import com.shop.domain.member.dto.ReissueRequest;
import com.shop.domain.member.dto.SignupRequest;
import com.shop.domain.member.dto.SignupResponse;
import com.shop.domain.member.dto.TokenResponse;
import com.shop.domain.member.service.AuthService;
import com.shop.global.jwt.JwtProvider;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = "회원가입·로그인·토큰")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "회원가입", description = "성공 시 201과 memberId를 반환합니다.")
    @PostMapping("/signup")
    public ResponseEntity<ApiResponse<SignupResponse>> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(authService.signup(request)));
    }

    @Operation(summary = "로그인", description = "Access Token(30분)과 Refresh Token(14일)을 발급합니다.")
    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return ApiResponse.success(authService.login(request));
    }

    @Operation(summary = "토큰 재발급", description = "Refresh Token으로 두 토큰을 모두 새로 발급합니다. 사용한 Refresh Token은 다시 쓸 수 없습니다.")
    @PostMapping("/reissue")
    public ApiResponse<TokenResponse> reissue(@Valid @RequestBody ReissueRequest request) {
        return ApiResponse.success(authService.reissue(request.refreshToken()));
    }

    @Operation(summary = "로그아웃", description = "Refresh Token을 삭제하고 현재 Access Token을 사용 중지합니다.")
    @PostMapping("/logout")
    public ApiResponse<Void> logout(@AuthenticationPrincipal Long memberId, HttpServletRequest request) {
        authService.logout(memberId, JwtProvider.resolveToken(request));
        return ApiResponse.success();
    }
}
