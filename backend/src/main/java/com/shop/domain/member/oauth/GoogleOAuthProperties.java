package com.shop.domain.member.oauth;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 구글 로그인 설정 (app.oauth.google). client-id·client-secret은 backend/.env(GOOGLE_CLIENT_ID·GOOGLE_CLIENT_SECRET)에서 읽는다.
 * 둘 중 하나라도 비어 있으면 구글 로그인 요청은 AUTH_007(503)으로 응답하고 서버는 정상 기동한다.
 *
 * @param redirectUris 프론트가 보낼 수 있는 콜백 주소 (구글 콘솔에 등록한 주소와 같아야 함). 목록에 없으면 AUTH_010
 */
@ConfigurationProperties(prefix = "app.oauth.google")
public record GoogleOAuthProperties(
        @DefaultValue("") String clientId,
        @DefaultValue("") String clientSecret,
        @DefaultValue({"https://team4-shop.duckdns.org/oauth/google/callback",
                "http://localhost:5173/oauth/google/callback"}) List<String> redirectUris,
        @DefaultValue("https://oauth2.googleapis.com/token") String tokenUri,
        @DefaultValue("https://openidconnect.googleapis.com/v1/userinfo") String userInfoUri,
        @DefaultValue("3s") Duration connectTimeout,
        @DefaultValue("5s") Duration readTimeout) {

    public boolean configured() {
        return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
    }

    public boolean allowsRedirectUri(String redirectUri) {
        return redirectUri != null && redirectUris != null && redirectUris.contains(redirectUri);
    }

    /** 로그에 비밀값이 찍히지 않게 (record 기본 toString은 모든 값을 보여 준다) */
    @Override
    public String toString() {
        return "GoogleOAuthProperties[configured=" + configured() + ", redirectUris=" + redirectUris + "]";
    }
}
