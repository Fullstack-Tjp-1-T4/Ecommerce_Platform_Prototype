package com.shop.global.jwt;

import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.global.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * 인증이 필요한 URL을 로그인 없이 호출했을 때 401 응답.
 * - 토큰 없음 → AUTH_005
 * - 토큰 만료 → AUTH_002, 잘못된/로그아웃된 토큰 → AUTH_003 (필터가 담아 둔 코드)
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final SecurityErrorResponder responder;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        Object attribute = request.getAttribute(JwtAuthenticationFilter.ERROR_CODE_ATTRIBUTE);
        ErrorCode errorCode = attribute instanceof ErrorCode code ? code : MemberErrorCode.LOGIN_REQUIRED;
        responder.write(response, errorCode);
    }
}
