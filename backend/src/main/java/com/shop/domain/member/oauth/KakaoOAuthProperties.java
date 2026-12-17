package com.shop.domain.member.oauth;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 카카오 로그인 설정 (app.oauth.kakao). backend/.env(KAKAO_REST_API_KEY·KAKAO_CLIENT_SECRET)에서 읽는다.
 * REST API 키가 비어 있으면 카카오 로그인 요청은 AUTH_007(503)으로 응답하고 서버는 정상 기동한다.
 *
 * @param clientId     REST API 키 (프론트의 VITE_KAKAO_REST_API_KEY와 같은 값)
 * @param clientSecret 카카오 콘솔에서 Client Secret을 켠 경우에만 필요. 비어 있으면 보내지 않는다
 * @param redirectUris 프론트가 보낼 수 있는 콜백 주소 (카카오 콘솔에 등록한 Redirect URI와 같아야 함). 목록에 없으면 AUTH_010
 */
@ConfigurationProperties(prefix = "app.oauth.kakao")
public record KakaoOAuthProperties(
        @DefaultValue("") String clientId,
        @DefaultValue("") String clientSecret,
        @DefaultValue({"https://team4-shop.duckdns.org/oauth/kakao/callback",
                "http://localhost:5173/oauth/kakao/callback"}) List<String> redirectUris,
        @DefaultValue("https://kauth.kakao.com/oauth/token") String tokenUri,
        @DefaultValue("https://kapi.kakao.com/v2/user/me") String userInfoUri,
        @DefaultValue("3s") Duration connectTimeout,
        @DefaultValue("5s") Duration readTimeout) {

    public boolean configured() {
        return clientId != null && !clientId.isBlank();
    }

    public boolean hasClientSecret() {
        return clientSecret != null && !clientSecret.isBlank();
    }

    public boolean allowsRedirectUri(String redirectUri) {
        return redirectUri != null && redirectUris != null && redirectUris.contains(redirectUri);
    }

    /** 로그에 비밀값이 찍히지 않게 (record 기본 toString은 모든 값을 보여 준다) */
    @Override
    public String toString() {
        return "KakaoOAuthProperties[configured=" + configured() + ", redirectUris=" + redirectUris + "]";
    }
}
