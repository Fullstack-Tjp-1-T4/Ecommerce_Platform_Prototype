package com.shop.global.jwt;

import com.shop.domain.member.entity.Role;
import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.global.exception.CustomException;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청 헤더의 Access Token을 검증하고 로그인 정보를 SecurityContext에 넣는다.
 * principal = Long memberId → 컨트롤러에서 @AuthenticationPrincipal Long memberId로 받는다.
 *
 * 주의: @Component를 붙이지 않는다. (붙이면 서블릿 필터로 한 번 더 등록되어 두 번 실행됨)
 * SecurityConfig에서 new로 만들어 등록한다.
 *
 * 토큰이 잘못돼도 여기서 바로 응답하지 않고, 에러 코드를 request attribute에 담아 둔다.
 * 인증이 필요한 URL이면 JwtAuthenticationEntryPoint가 그 코드로 401 응답을 만든다.
 */
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** EntryPoint가 읽어 갈 에러 코드 attribute 이름 */
    public static final String ERROR_CODE_ATTRIBUTE = "jwtErrorCode";

    private final JwtProvider jwtProvider;
    private final TokenStore tokenStore;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String token = JwtProvider.resolveToken(request);
        if (token != null) {
            authenticate(token, request);
        }
        filterChain.doFilter(request, response);
    }

    private void authenticate(String token, HttpServletRequest request) {
        try {
            Claims claims = jwtProvider.parseAccessToken(token);
            if (tokenStore.isBlacklisted(token)) { // 로그아웃된 토큰
                request.setAttribute(ERROR_CODE_ATTRIBUTE, MemberErrorCode.INVALID_TOKEN);
                return;
            }
            Long memberId = jwtProvider.getMemberId(claims);
            Role role = jwtProvider.getRole(claims);
            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    memberId, null, List.of(new SimpleGrantedAuthority(role.getAuthority())));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (CustomException e) {
            request.setAttribute(ERROR_CODE_ATTRIBUTE, e.getErrorCode());
        } catch (RuntimeException e) { // role 값이 이상한 경우 등
            request.setAttribute(ERROR_CODE_ATTRIBUTE, MemberErrorCode.INVALID_TOKEN);
        }
    }
}
