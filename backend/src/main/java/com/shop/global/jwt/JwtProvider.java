package com.shop.global.jwt;

import com.shop.domain.member.entity.Role;
import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.global.exception.CustomException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * JWT 발급·검증.
 * - Access Token: sub=memberId, role, type=access (기본 15분)
 * - Refresh Token: sub=memberId, type=refresh, rem=로그인 상태 유지 여부
 *   (기본: 유지 안 함 30분 / 유지 7일). 재발급 때 rem을 그대로 이어 받아 같은 기간으로 다시 발급한다.
 *   rem은 서명된 토큰 안에 있어서 바꿀 수 없고, rem이 없는 예전 토큰은 "유지 안 함"으로 본다.
 * 모든 토큰에 jti(고유 ID)를 넣어, 같은 초에 발급해도 토큰 문자열이 겹치지 않게 한다.
 */
@Component
public class JwtProvider {

    public static final String BEARER_PREFIX = "Bearer ";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_TYPE = "type";
    private static final String CLAIM_REMEMBER = "rem";
    private static final String TYPE_ACCESS = "access";
    private static final String TYPE_REFRESH = "refresh";
    /** HS256은 256비트(32바이트) 이상의 키가 필요하다 */
    static final int MIN_SECRET_BYTES = 32;

    private final SecretKey key;
    private final Duration accessTokenValidity;
    private final Duration refreshTokenValidity;
    private final Duration refreshTokenRememberValidity;

    public JwtProvider(JwtProperties properties) {
        String secret = properties.secret();
        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException(
                    "JWT_SECRET이 비어 있습니다. 로컬은 backend/.env, 배포 서버는 환경변수에 JWT_SECRET을 설정하세요. "
                            + "(.env.example, backend/README \"배포 전 체크리스트\" 참고)");
        }
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MIN_SECRET_BYTES) {
            // 키 값은 메시지에 넣지 않는다 (로그에 남지 않게)
            throw new IllegalStateException(
                    "JWT_SECRET이 너무 짧습니다: " + secretBytes.length + "바이트 (최소 " + MIN_SECRET_BYTES
                            + "바이트, 영문·숫자 기준 32자). backend/README \"배포 전 체크리스트\"의 키 생성 방법을 참고하세요.");
        }
        this.key = Keys.hmacShaKeyFor(secretBytes);
        this.accessTokenValidity = properties.accessTokenValidity();
        this.refreshTokenValidity = properties.refreshTokenValidity();
        this.refreshTokenRememberValidity = properties.refreshTokenRememberValidity();
    }

    public String createAccessToken(Long memberId, Role role) {
        return Jwts.builder()
                .subject(String.valueOf(memberId))
                .claim(CLAIM_ROLE, role.name())
                .claim(CLAIM_TYPE, TYPE_ACCESS)
                .id(UUID.randomUUID().toString())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + accessTokenValidity.toMillis()))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /** "로그인 상태 유지" 안 함 Refresh Token */
    public String createRefreshToken(Long memberId) {
        return createRefreshToken(memberId, false);
    }

    /** rememberMe면 유지 기간(기본 7일), 아니면 기본 기간(기본 30분) */
    public String createRefreshToken(Long memberId, boolean rememberMe) {
        return Jwts.builder()
                .subject(String.valueOf(memberId))
                .claim(CLAIM_TYPE, TYPE_REFRESH)
                .claim(CLAIM_REMEMBER, rememberMe)
                .id(UUID.randomUUID().toString())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + getRefreshTokenValidity(rememberMe).toMillis()))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /** Access Token 검증 후 Claims 반환. 실패하면 AUTH_002(만료) / AUTH_003(그 외) */
    public Claims parseAccessToken(String token) {
        Claims claims = parse(token);
        if (!TYPE_ACCESS.equals(claims.get(CLAIM_TYPE, String.class))) {
            throw new CustomException(MemberErrorCode.INVALID_TOKEN);
        }
        return claims;
    }

    /** Refresh Token 검증 후 Claims 반환 */
    public Claims parseRefreshToken(String token) {
        Claims claims = parse(token);
        if (!TYPE_REFRESH.equals(claims.get(CLAIM_TYPE, String.class))) {
            throw new CustomException(MemberErrorCode.INVALID_TOKEN);
        }
        return claims;
    }

    public Long getMemberId(Claims claims) {
        return Long.valueOf(claims.getSubject());
    }

    public Role getRole(Claims claims) {
        return Role.valueOf(claims.get(CLAIM_ROLE, String.class));
    }

    /** 토큰이 만료될 때까지 남은 시간 (블랙리스트·Refresh Token 저장 TTL에 사용) */
    public Duration getRemainingValidity(Claims claims) {
        long remainMillis = claims.getExpiration().getTime() - System.currentTimeMillis();
        return Duration.ofMillis(Math.max(remainMillis, 0));
    }

    public Duration getRefreshTokenValidity() {
        return refreshTokenValidity;
    }

    public Duration getRefreshTokenValidity(boolean rememberMe) {
        return rememberMe ? refreshTokenRememberValidity : refreshTokenValidity;
    }

    /** Refresh Token의 "로그인 상태 유지" 여부 (rem이 없는 예전 토큰은 false) */
    public boolean isRememberMe(Claims claims) {
        return Boolean.TRUE.equals(claims.get(CLAIM_REMEMBER, Boolean.class));
    }

    /** "Authorization: Bearer xxx" 헤더에서 토큰만 꺼낸다. 없으면 null */
    public static String resolveToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(header) && header.startsWith(BEARER_PREFIX)) {
            return header.substring(BEARER_PREFIX.length()).trim();
        }
        return null;
    }

    private Claims parse(String token) {
        try {
            return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        } catch (ExpiredJwtException e) {
            throw new CustomException(MemberErrorCode.EXPIRED_TOKEN);
        } catch (JwtException | IllegalArgumentException e) {
            throw new CustomException(MemberErrorCode.INVALID_TOKEN);
        }
    }
}
