package com.shop.domain.member.oauth;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.global.exception.CustomException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 카카오 OAuth 호출: 인가 코드 → access token 교환 → 사용자 정보(/v2/user/me) 조회.
 * 인가 코드·토큰·client secret은 로그에 남기지 않는다 (상태 코드와 카카오 error 이름만 남김).
 *
 * 실패 변환
 * - 토큰 교환 invalid_grant (코드 만료·재사용·redirect_uri 불일치) → AUTH_012 (400)
 * - invalid_client·unauthorized_client (REST API 키·Client Secret 설정 오류) → AUTH_007 (503)
 * - 그 밖의 오류·응답 시간 초과·연결 실패 → AUTH_011 (502)
 */
@Slf4j
public class KakaoOAuthClient {

    private final RestClient restClient;
    private final KakaoOAuthProperties properties;
    private final ObjectMapper objectMapper;

    public KakaoOAuthClient(RestClient.Builder restClientBuilder, KakaoOAuthProperties properties,
                             ObjectMapper objectMapper) {
        this.restClient = restClientBuilder.build();
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public KakaoUserInfo fetchUser(String code, String redirectUri) {
        return getUserInfo(exchangeCode(code, redirectUri));
    }

    private String exchangeCode(String code, String redirectUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("client_id", properties.clientId());
        if (properties.hasClientSecret()) {
            form.add("client_secret", properties.clientSecret());
        }
        form.add("redirect_uri", redirectUri);
        try {
            TokenResponse response = restClient.post()
                    .uri(properties.tokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(form)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, res) -> {
                        throw tokenError(res);
                    })
                    .body(TokenResponse.class);
            if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
                log.warn("[카카오 로그인] 토큰 교환 응답에 access token이 없습니다.");
                throw new CustomException(MemberErrorCode.SOCIAL_PROVIDER_ERROR);
            }
            return response.accessToken();
        } catch (RestClientException e) {
            log.warn("[카카오 로그인] 토큰 교환 통신 실패: {}", e.getClass().getSimpleName());
            throw new CustomException(MemberErrorCode.SOCIAL_PROVIDER_ERROR);
        }
    }

    private KakaoUserInfo getUserInfo(String accessToken) {
        try {
            KakaoUserInfo userInfo = restClient.get()
                    .uri(properties.userInfoUri())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, res) -> {
                        log.warn("[카카오 로그인] 사용자 정보 조회 실패: status={}", res.getStatusCode().value());
                        throw new CustomException(MemberErrorCode.SOCIAL_PROVIDER_ERROR);
                    })
                    .body(KakaoUserInfo.class);
            if (userInfo == null || userInfo.id() == null) {
                log.warn("[카카오 로그인] 사용자 정보에 회원번호(id)가 없습니다.");
                throw new CustomException(MemberErrorCode.SOCIAL_PROVIDER_ERROR);
            }
            return userInfo;
        } catch (RestClientException e) {
            log.warn("[카카오 로그인] 사용자 정보 통신 실패: {}", e.getClass().getSimpleName());
            throw new CustomException(MemberErrorCode.SOCIAL_PROVIDER_ERROR);
        }
    }

    private CustomException tokenError(ClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        String error = errorName(response);
        log.warn("[카카오 로그인] 토큰 교환 실패: status={}, error={}", status, error);
        if ("invalid_grant".equals(error)) {
            return new CustomException(MemberErrorCode.SOCIAL_INVALID_CODE);
        }
        if ("invalid_client".equals(error) || "unauthorized_client".equals(error)) {
            return new CustomException(MemberErrorCode.SOCIAL_NOT_CONFIGURED);
        }
        return new CustomException(MemberErrorCode.SOCIAL_PROVIDER_ERROR);
    }

    /** 카카오 오류 응답의 error 이름만 꺼낸다 (예: invalid_grant). 짧은 영문 이름만 허용 */
    private String errorName(ClientHttpResponse response) {
        try {
            String body = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
            JsonNode error = objectMapper.readTree(body).path("error");
            String name = error.isTextual() ? error.asText() : "";
            return name.matches("[a-z_]{1,40}") ? name : "unknown";
        } catch (IOException | RuntimeException e) {
            return "unknown";
        }
    }

    record TokenResponse(@JsonProperty("access_token") String accessToken) {
    }
}
