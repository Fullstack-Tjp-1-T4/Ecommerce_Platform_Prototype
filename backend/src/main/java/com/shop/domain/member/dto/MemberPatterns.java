package com.shop.domain.member.dto;

/** 회원 입력값 검증에 쓰는 정규식과 메시지 (회원가입·내 정보 수정·비밀번호 변경에서 같이 쓴다) */
public final class MemberPatterns {

    /** 영문과 숫자를 각각 1개 이상 포함, 공백 없이 8~20자 (특수문자는 허용) */
    public static final String PASSWORD = "^(?=.*[A-Za-z])(?=.*\\d)\\S{8,20}$";
    public static final String PASSWORD_MESSAGE = "비밀번호는 영문과 숫자를 포함해 공백 없이 8~20자로 입력해 주세요.";

    /** 휴대폰 번호: 010-1234-5678 또는 01012345678 */
    public static final String PHONE = "^01[016789]-?\\d{3,4}-?\\d{4}$";
    public static final String PHONE_MESSAGE = "전화번호 형식이 올바르지 않습니다. (예: 010-1234-5678)";

    private MemberPatterns() {
    }
}
