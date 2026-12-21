package com.shop.domain.member.exception;

import com.shop.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 회원(MEMBER)·인증(AUTH) 에러 코드 */
@Getter
@RequiredArgsConstructor
public enum MemberErrorCode implements ErrorCode {

    // 회원
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "MEMBER_001", "이미 가입된 이메일입니다."),
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "MEMBER_002", "회원을 찾을 수 없습니다."),
    DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "MEMBER_003", "이미 사용 중인 닉네임입니다."),
    PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "MEMBER_004", "현재 비밀번호가 일치하지 않습니다."),
    ADMIN_CANNOT_WITHDRAW(HttpStatus.BAD_REQUEST, "MEMBER_005", "관리자 계정은 탈퇴할 수 없습니다."),
    SOCIAL_PASSWORD_NOT_SUPPORTED(HttpStatus.BAD_REQUEST, "MEMBER_006", "소셜 로그인 회원은 비밀번호를 변경할 수 없습니다."),

    // 인증
    LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "AUTH_001", "이메일 또는 비밀번호가 일치하지 않습니다."),
    EXPIRED_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH_002", "토큰이 만료되었습니다."),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH_003", "유효하지 않은 토큰입니다."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "AUTH_004", "접근 권한이 없습니다."),
    LOGIN_REQUIRED(HttpStatus.UNAUTHORIZED, "AUTH_005", "로그인이 필요합니다."),
    TOO_MANY_LOGIN_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "AUTH_006", "로그인 시도가 너무 많습니다. 잠시 후 다시 시도해 주세요."),

    // 소셜 로그인
    SOCIAL_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_007", "지금은 이 소셜 로그인을 사용할 수 없습니다."),
    SOCIAL_EMAIL_ALREADY_REGISTERED(HttpStatus.CONFLICT, "AUTH_008", "이미 이메일로 가입된 계정입니다."),
    SOCIAL_EMAIL_NOT_VERIFIED(HttpStatus.BAD_REQUEST, "AUTH_009", "이메일 인증이 완료된 소셜 계정만 사용할 수 있습니다."),
    SOCIAL_INVALID_REDIRECT_URI(HttpStatus.BAD_REQUEST, "AUTH_010", "허용되지 않은 로그인 주소입니다."),
    SOCIAL_PROVIDER_ERROR(HttpStatus.BAD_GATEWAY, "AUTH_011", "소셜 로그인 서버와 통신하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    SOCIAL_INVALID_CODE(HttpStatus.BAD_REQUEST, "AUTH_012", "소셜 로그인 시간이 지났습니다. 다시 시도해 주세요."),

    // 계정 찾기
    TOO_MANY_FIND_ACCOUNT_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "AUTH_013", "요청이 너무 많아요. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
